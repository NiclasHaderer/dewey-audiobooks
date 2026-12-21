import { registerRoute } from "workbox-routing"
import { AUTHORIZATION_CHANGED, AUTHORIZATION_REQUEST, COVER_CACHE } from "./app-worker-protocol"
import { coverPath } from "./media-paths"

declare const self: ServiceWorkerGlobalScope

type RouterCondition = { urlPattern: URLPattern } | { not: RouterCondition }

interface RouterRule {
  condition: RouterCondition
  source: "network" | "cache"
}

const COVERS = coverPath("*")

const ANSWER_TIMEOUT_MS = 10_000

const askPage = async (clientId: string): Promise<string | undefined> => {
  const client = await self.clients.get(clientId)
  if (!client) return undefined
  const { port1, port2 } = new MessageChannel()
  const answer = new Promise<string | undefined>(resolve => {
    port1.onmessage = event => resolve(event.data as string | undefined)
    // The page can be closed before it answers.
    setTimeout(() => resolve(undefined), ANSWER_TIMEOUT_MS)
  })
  client.postMessage(AUTHORIZATION_REQUEST, [port2])
  return answer
}

// The page is slow to answer while it loads, so don't ask it for the token on every cover. Keep the token until the
// page says it changed, or the server rejects it.
let authorization: Promise<string | undefined> | undefined

const currentAuthorization = (clientId: string) =>
  (authorization ??= askPage(clientId).then(header => {
    if (!header) authorization = undefined
    return header
  }))

const send = (url: string, header: string | undefined) =>
  fetch(url, { headers: header ? { Authorization: header } : {}, mode: "cors", credentials: "omit" })

const authorized = async (event: FetchEvent): Promise<Response> => {
  const asked = currentAuthorization(event.clientId)
  const response = await send(event.request.url, await asked)
  if (response.status !== 401) return response
  if (authorization === asked) authorization = undefined
  return send(event.request.url, await currentAuthorization(event.clientId))
}

// Because of the token header, Chromium sends a CORS preflight before it loads a cover. It forgets the answer when the
// app closes, so after a restart even covers in the HTTP cache would have to wait for the server. So covers are kept
// here. They can't be outdated, because a changed cover gets a new ID.
const loadCover = async (event: FetchEvent): Promise<Response> => {
  const cache = await caches.open(COVER_CACHE)
  const kept = await cache.match(event.request.url)
  if (kept) return kept
  const response = await authorized(event)
  if (response.status === 200) event.waitUntil(cache.put(event.request.url, response.clone()))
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
  self.addEventListener("message", event => {
    if (event.data === AUTHORIZATION_CHANGED) authorization = undefined
  })
  const covers = new URLPattern({ pathname: COVERS })
  registerRoute(
    ({ url, request }) => request.mode === "no-cors" && covers.test(url),
    ({ event }) => loadCover(event as FetchEvent)
  )
}
