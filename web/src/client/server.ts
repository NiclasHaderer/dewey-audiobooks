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

// Capacitor's fetch patch sends requests to another origin through the native HTTP stack, whose cookie jar keeps the
// SameSite=Strict auth cookies that a cross-site request from the WebView would drop.
export const serverUrl = (path: string): string => serverOrigin() + path

// <img> and <audio> load without fetch, so the patch never sees them. Capacitor's interceptor route at the app's own
// origin hands them to the same native stack, which streams the answer and passes Range headers on for seeking.
export const mediaUrl = (path: string): string =>
  isNativeApp ? `/_capacitor_http_interceptor_?u=${encodeURIComponent(serverUrl(path))}` : path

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
