import { registerRoute } from "workbox-routing"
import { AUTHORIZATION_REQUEST, COVER_CACHE } from "./app-worker-protocol"

declare const self: ServiceWorkerGlobalScope

type RouterCondition = { urlPattern: URLPattern } | { not: RouterCondition }

interface RouterRule {
  condition: RouterCondition
  source: "network" | "cache"
}

const COVERS = "/api/stream/images/*"

const askPage = async (clientId: string): Promise<string | undefined> => {
  const client = await self.clients.get(clientId)
  if (!client) return undefined
  const { port1, port2 } = new MessageChannel()
  const answer = new Promise<string | undefined>(resolve => {
    port1.onmessage = event => resolve(event.data as string | undefined)
  })
  client.postMessage(AUTHORIZATION_REQUEST, [port2])
  return answer
}

// The page's main thread is busy while it loads, so asking it for every cover would hold each one back. The answer is
// kept until a 401 shows the page has renewed the token since.
let authorization: Promise<string | undefined> | undefined

const send = (url: string, header: string | undefined) =>
  fetch(url, { headers: header ? { Authorization: header } : {}, mode: "cors", credentials: "omit" })

const authorized = async (event: FetchEvent): Promise<Response> => {
  const asked = (authorization ??= askPage(event.clientId))
  const response = await send(event.request.url, await asked)
  if (response.status !== 401) return response
  if (authorization === asked) authorization = askPage(event.clientId)
  return send(event.request.url, await authorization)
}

// The bearer header forces a preflight, and Chromium forgets preflights with the process, so after a cold start even a
// cover in the HTTP cache would cost a round trip. One the server calls immutable is kept here and answered without
// the network.
const loadCover = async (event: FetchEvent): Promise<Response> => {
  const cache = await caches.open(COVER_CACHE)
  const kept = await cache.match(event.request.url)
  if (kept) return kept
  const response = await authorized(event)
  if (response.status === 200 && /\bimmutable\b/.test(response.headers.get("Cache-Control") ?? "")) {
    event.waitUntil(cache.put(event.request.url, response.clone()))
  }
  return response
}

// An <img> cannot send a header, and the SameSite=Strict cookie stays behind on the cross-site request from the app's
// pages, so the worker loads covers again with the bearer token.
export const handleApp = () => {
  self.addEventListener("install", event => {
    // Chromium keeps no copy of what Capacitor answers through shouldInterceptRequest, so without this every start
    // reads the bundles through Capacitor again. They carry their hash in the name, so the copy precached with this
    // build is always the right one. Everything but covers skips the worker, so nothing waits for it to start.
    const rules: RouterRule[] = [
      {
        condition: { urlPattern: new URLPattern({ pathname: "/assets/*", baseURL: self.location.origin }) },
        source: "cache",
      },
      { condition: { not: { urlPattern: new URLPattern({ pathname: COVERS }) } }, source: "network" },
    ]
    event.waitUntil((event as unknown as { addRoutes: (rules: RouterRule[]) => Promise<void> }).addRoutes(rules))
    void self.skipWaiting()
  })
  self.addEventListener("activate", event => event.waitUntil(self.clients.claim()))
  const covers = new URLPattern({ pathname: COVERS })
  registerRoute(
    ({ url, request }) => request.mode === "no-cors" && covers.test(url),
    ({ event }) => loadCover(event as FetchEvent)
  )
}
