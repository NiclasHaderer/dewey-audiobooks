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

// The page is slow to answer while it loads, so don't ask it for the token on every cover. Keep the token and only ask
// again after a 401.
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

// Because of the token header, Chromium sends a CORS preflight before it loads a cover. It forgets the answer when the
// app closes, so after a restart even covers in the HTTP cache would have to wait for the server. Covers that never
// change are kept here, so they load without the network.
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

// The server only sends covers to logged-in users, but an <img> can't send the token. It can't use the session cookie
// either, because that is SameSite=Strict and the app's pages are on a different site than the server. So the worker
// loads the covers and adds the token.
export const handleApp = () => {
  self.addEventListener("install", event => {
    // Chromium doesn't cache the files Capacitor serves, so it would read all bundles again on every start. Take them
    // from the worker's cache instead. They can't be outdated, because their names contain a hash.
    //
    // Everything else except covers skips the worker, so it doesn't have to wait for the worker to start.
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
