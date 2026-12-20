// The server is self-hosted, so having internet does not mean it answers: the phone may have left its home network.
// API calls report whether they got an answer, and while none does, a probe keeps asking, so the app notices the server
// coming back even when nothing else sends requests.
import { serverUrl, webFetch } from "./server"

const PROBE_INTERVAL = 15_000

let reachable = true
let probing: ReturnType<typeof setInterval> | undefined
const listeners = new Set<() => void>()

const probe = () =>
  webFetch(serverUrl("/api/version"), { cache: "no-store" }).then(
    () => noteServerReached(true),
    () => noteServerReached(false)
  )

export const noteServerReached = (answered: boolean) => {
  if (answered === reachable) return
  reachable = answered
  clearInterval(probing)
  probing = answered ? undefined : setInterval(() => void probe(), PROBE_INTERVAL)
  listeners.forEach(listener => listener())
}

export const serverReachable = () => reachable

export const subscribeServerReachable = (listener: () => void) => {
  listeners.add(listener)
  return () => void listeners.delete(listener)
}

// A phone coming back to the app, or onto a network, is the likeliest moment for the server to be back.
const probeIfUnreachable = () => {
  if (!reachable && document.visibilityState === "visible") void probe()
}
window.addEventListener("online", probeIfUnreachable)
document.addEventListener("visibilitychange", probeIfUnreachable)
