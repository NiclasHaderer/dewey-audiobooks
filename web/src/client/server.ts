import { Capacitor } from "@capacitor/core"
import type { ApiCallData, ApiSocketData } from "./generated/client"
import { persistKey } from "./persistence"

export const isNativeApp = Capacitor.isNativePlatform()

const SERVER_KEY = persistKey("server")

const BEARER_SUBPROTOCOL = "dewey.bearer"

// The app's pages are served from http://localhost, so the server is only known from what was entered at login. On
// the web the pages come from the server itself and every path stays relative.
export const serverOrigin = (): string => (isNativeApp ? (localStorage.getItem(SERVER_KEY) ?? "") : "")

// Accepts what people type, such as 192.168.1.10:8080, as well as full URLs.
export const parseServerAddress = (address: string): string | undefined =>
  URL.parse(/^https?:\/\//.test(address) ? address : `http://${address}`)?.origin

export const setServerOrigin = (origin: string) => localStorage.setItem(SERVER_KEY, origin)

// Capacitor's fetch patch sends requests to another origin through the native HTTP stack, whose cookie jar keeps the
// SameSite=Strict auth cookies that a cross-site request from the WebView would drop.
export const serverUrl = (path: string): string => serverOrigin() + path

const MEDIA_PREFIX = "/_capacitor_http_interceptor_?u="
const FILE_PREFIX = "/_capacitor_file_"

// An <img> loads without fetch, so the patch never sees it. Capacitor's interceptor route at the app's own origin
// hands it to the same native stack.
export const mediaUrl = (path: string): string =>
  isNativeApp ? `${MEDIA_PREFIX}${encodeURIComponent(serverUrl(path))}` : path

// The native player loads outside the WebView, so it needs the address behind a media URL or behind Capacitor's route
// to a downloaded file.
export const nativeMediaUri = (src: string): string => {
  const { pathname, search } = new URL(src, location.href)
  const path = pathname + search
  if (path.startsWith(MEDIA_PREFIX)) return decodeURIComponent(path.slice(MEDIA_PREFIX.length))
  if (path.startsWith(FILE_PREFIX)) return `file://${decodeURI(path.slice(FILE_PREFIX.length))}`
  return src
}

export const serverFetch = (callData: ApiCallData) =>
  fetch(serverUrl(callData.route), {
    method: callData.method,
    headers: callData.headers,
    body: callData.bodySerializer(callData.body),
  })

// A WebSocket bypasses the native stack too, and cannot carry headers, so the app hands its token over as a
// subprotocol the server reads instead.
export const serverSocket =
  (accessToken: () => string | undefined) =>
  ({ route }: ApiSocketData): WebSocket => {
    if (!isNativeApp) return new WebSocket(route)
    const token = accessToken()
    const url = serverUrl(route).replace(/^http/, "ws")
    return token ? new WebSocket(url, [BEARER_SUBPROTOCOL, token]) : new WebSocket(url)
  }
