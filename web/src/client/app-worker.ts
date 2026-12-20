import { APP_WORKER_PARAM, AUTHORIZATION_REQUEST } from "./app-worker-protocol"
import { isNativeApp } from "./server"
import { authorizationHeader } from "./session"

export const registerAppWorker = () => {
  if (!isNativeApp) return
  void navigator.serviceWorker.register(`/sw.js?${APP_WORKER_PARAM}`)
  navigator.serviceWorker.addEventListener("message", (event: MessageEvent) => {
    if (event.data !== AUTHORIZATION_REQUEST) return
    void authorizationHeader().then(header => event.ports[0].postMessage(header.success ? header.body : undefined))
  })
}
