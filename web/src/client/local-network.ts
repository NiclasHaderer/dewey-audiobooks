import { useEffect, useState } from "react"
import { runtime } from "@dewey/runtime"

// The user may grant it in the system settings, so it is checked again whenever the app comes back.
export const useLocalNetworkAccess = () => {
  const [granted, setGranted] = useState(true)
  useEffect(() => {
    const check = () => void runtime.localNetwork.isGranted().then(result => setGranted(result.granted))
    check()
    const onVisible = () => document.visibilityState === "visible" && check()
    document.addEventListener("visibilitychange", onVisible)
    return () => document.removeEventListener("visibilitychange", onVisible)
  }, [])
  const request = () => void runtime.localNetwork.request().then(result => setGranted(result.granted))
  return { granted, request }
}
