import { host } from "../host"
import {
  APP_WORKER_PARAM,
  AUTHORIZATION_CHANGED,
  AUTHORIZATION_REQUEST,
  ServerAuthorization,
} from "./app-worker-protocol"

const isActive = ({ installing }: ServiceWorkerRegistration) =>
  new Promise<void>(resolve => {
    if (navigator.serviceWorker.controller || !installing) return resolve()
    navigator.serviceWorker.addEventListener("controllerchange", () => resolve(), { once: true })
    installing.addEventListener("statechange", () => {
      if (installing.state === "activated" || installing.state === "redundant") resolve()
    })
  })

// Waits for the worker, because covers only load through it. That takes a moment on the first start after the app was
// installed. If the worker fails, the app starts without covers.
export const registerAppWorker = async () => {
  const { server } = host()
  navigator.serviceWorker.addEventListener("message", (event: MessageEvent) => {
    if (event.data !== AUTHORIZATION_REQUEST) return
    const header = server.authorization()
    const authorization: ServerAuthorization | undefined = header ? { origin: server.origin(), header } : undefined
    event.ports[0].postMessage(authorization)
  })
  server.onSessionChange(() => navigator.serviceWorker.controller?.postMessage(AUTHORIZATION_CHANGED))
  await navigator.serviceWorker
    .register(`/sw.js?${APP_WORKER_PARAM}`)
    .then(isActive)
    .catch(() => undefined)
}
