import { isNativeApp } from "@dewey/runtime/native-plugins"
import { appStorage } from "./app-storage"
import type { ApiCallData, ApiSocketData } from "./generated/client"
import { authorizedFetch, storedLogin } from "./session"

export { isNativeApp }

const BEARER_SUBPROTOCOL = "dewey.bearer"

// The app's pages are served from http://localhost, so the server is only known from what was entered at login. On
// the web the pages come from the server itself and every path stays relative.
export const serverOrigin = (): string => (isNativeApp ? (appStorage.getItem(SERVER_KEY) ?? "") : "")

// Accepts full URLs as well as bare addresses, which get https so a password is never sent in plain text unless the
// user typed http:// themselves.
export const parseServerAddress = (address: string): string | undefined =>
  URL.parse(/^https?:\/\//.test(address) ? address : `https://${address}`)?.origin

export const setServerOrigin = (origin: string) => appStorage.setItem(SERVER_KEY, origin)

export const serverUrl = (path: string): string => serverOrigin() + path

export const sendTo =
  (origin: () => string) =>
  ({ requiresAuth, route, method, headers, body, bodySerializer }: ApiCallData): Promise<Response> =>
    (requiresAuth ? authorizedFetch : fetch)(origin() + route, { method, headers, body: bodySerializer(body) })

// A WebSocket cannot carry headers and the server takes no cookie on a socket, so the token goes over as a subprotocol.
export const serverSocket = ({ route }: ApiSocketData): WebSocket => {
  const { token } = storedLogin()
  const url = serverUrl(route).replace(/^http/, "ws")
  return token ? new WebSocket(url, [BEARER_SUBPROTOCOL, token]) : new WebSocket(url)
}
