import { Capacitor } from "@capacitor/core"
import type { ApiCallData, ApiSocketData } from "./generated/client"
import { persistKey } from "./persistence"

export const isNativeApp = Capacitor.isNativePlatform()

const SERVER_KEY = persistKey("server")

const BEARER_SUBPROTOCOL = "dewey.bearer"

// The app's pages are served from http://localhost, so the server is only known from what was entered at login. On
// the web the pages come from the server itself and every path stays relative.
export const serverOrigin = (): string => (isNativeApp ? (localStorage.getItem(SERVER_KEY) ?? "") : "")

// Accepts full URLs as well as bare addresses, which get https so a password is never sent in plain text unless the
// user typed http:// themselves.
export const parseServerAddress = (address: string): string | undefined =>
  URL.parse(/^https?:\/\//.test(address) ? address : `https://${address}`)?.origin

export const setServerOrigin = (origin: string) => localStorage.setItem(SERVER_KEY, origin)

export const serverUrl = (path: string): string => serverOrigin() + path

const FILE_PREFIX = "/_capacitor_file_"

// Capacitor's URLs for downloaded files only work inside the WebView. The native player needs the real file path.
export const nativeMediaUri = (src: string): string => {
  const { pathname } = new URL(src, location.href)
  return pathname.startsWith(FILE_PREFIX) ? `file://${decodeURI(pathname.slice(FILE_PREFIX.length))}` : src
}

const fetchWith = (send: typeof fetch) => (callData: ApiCallData) =>
  send(serverUrl(callData.route), {
    method: callData.method,
    headers: callData.headers,
    body: callData.bodySerializer(callData.body),
  })

// In the app, Capacitor replaces fetch with its own native HTTP client. Session requests need that client, because the
// refresh cookie is SameSite=Strict and the WebView would not send it to the server. It also hides the cookie from the
// page.
export const sessionFetch = fetchWith(fetch)

// All other requests send the token and don't need the cookie. They use the WebView's original fetch, which Capacitor
// keeps as CapacitorWebFetch, because it supports HTTP/2 and caching and the native client doesn't.
export const webFetch: typeof fetch = (window as { CapacitorWebFetch?: typeof fetch }).CapacitorWebFetch ?? fetch

export const serverFetch = fetchWith(webFetch)

// A WebSocket cannot carry headers and the server takes no cookie on a socket, so the token goes over as a subprotocol.
export const serverSocket =
  (accessToken: () => string | undefined) =>
  ({ route }: ApiSocketData): WebSocket => {
    const token = accessToken()
    const url = serverUrl(route).replace(/^http/, "ws")
    return token ? new WebSocket(url, [BEARER_SUBPROTOCOL, token]) : new WebSocket(url)
  }
