import { useEffect, useState } from "react"
import { isNativeApp, native } from "@dewey/runtime/native-plugins"

// The user may grant it in the system settings, so it is checked again whenever the app comes back.
export const useLocalNetworkAccess = () => {
  const [granted, setGranted] = useState(true)
  useEffect(() => {
    if (!isNativeApp) return
    const check = () => void native.localNetwork.isGranted().then(result => setGranted(result.granted))
    check()
    const onVisible = () => document.visibilityState === "visible" && check()
    document.addEventListener("visibilitychange", onVisible)
    return () => document.removeEventListener("visibilitychange", onVisible)
  }, [])
  const request = () => void native.localNetwork.request().then(result => setGranted(result.granted))
  return { granted, request }
}
