import { host } from "../host"
import {
  APP_WORKER_PARAM,
  AUTHORIZATION_CHANGED,
  AUTHORIZATION_REQUEST,
  ServerAuthorization,
} from "./app-worker-protocol"

export const registerAppWorker = () => {
  const { server } = host()
  void navigator.serviceWorker.register(`/sw.js?${APP_WORKER_PARAM}`)
  navigator.serviceWorker.addEventListener("message", (event: MessageEvent) => {
    if (event.data !== AUTHORIZATION_REQUEST) return
    const header = server.authorization()
    const authorization: ServerAuthorization | undefined = header ? { origin: server.origin(), header } : undefined
    event.ports[0].postMessage(authorization)
  })
  server.onSessionChange(() => navigator.serviceWorker.controller?.postMessage(AUTHORIZATION_CHANGED))
}
