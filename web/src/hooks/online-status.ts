import { useSyncExternalStore } from "react"
import { serverReachable, subscribeServerReachable } from "@dewey/client/server-reachability"

export const subscribeOnline = (onChange: () => void) => {
  window.addEventListener("online", onChange)
  window.addEventListener("offline", onChange)
  const unsubscribe = subscribeServerReachable(onChange)
  return () => {
    window.removeEventListener("online", onChange)
    window.removeEventListener("offline", onChange)
    unsubscribe()
  }
}

// Online means the server answers, not just that there is a network.
export const isOnline = () => navigator.onLine && serverReachable()

export const useOnline = () => useSyncExternalStore(subscribeOnline, isOnline)
