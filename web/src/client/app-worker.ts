import {
  APP_WORKER_PARAM,
  AUTHORIZATION_CHANGED,
  AUTHORIZATION_REQUEST,
  ServerAuthorization,
} from "./app-worker-protocol"
import { isNativeApp, serverOrigin } from "./server"
import { authorizationHeader, useSession } from "./session"

export const registerAppWorker = () => {
  if (!isNativeApp) return
  void navigator.serviceWorker.register(`/sw.js?${APP_WORKER_PARAM}`)
  navigator.serviceWorker.addEventListener("message", (event: MessageEvent) => {
    if (event.data !== AUTHORIZATION_REQUEST) return
    const header = authorizationHeader()
    const authorization: ServerAuthorization | undefined = header ? { origin: serverOrigin(), header } : undefined
    event.ports[0].postMessage(authorization)
  })
  useSession.subscribe(() => navigator.serviceWorker.controller?.postMessage(AUTHORIZATION_CHANGED))
}
