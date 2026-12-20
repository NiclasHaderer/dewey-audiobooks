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

// The native player loads outside the WebView, so a downloaded file needs its path behind Capacitor's route to it.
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

// Capacitor's fetch patch sends these through the native HTTP stack, whose cookie jar keeps the SameSite=Strict
// refresh cookie that a cross-site request from the WebView would drop, and never shows it to the page.
export const sessionFetch = fetchWith(fetch)

// Everything else carries the bearer token and goes through the WebView's own stack, which the patch keeps as
// CapacitorWebFetch, for HTTP/2 and the HTTP cache the native stack lacks.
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
