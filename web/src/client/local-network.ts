import { registerPlugin } from "@capacitor/core"
import { useEffect, useState } from "react"
import { isNativeApp } from "./server"

interface LocalNetworkPlugin {
  isGranted: () => Promise<{ granted: boolean }>
  request: () => Promise<{ granted: boolean }>
}

const LocalNetwork = registerPlugin<LocalNetworkPlugin>("LocalNetwork")

// The user may grant it in the system settings, so it is checked again whenever the app comes back.
export const useLocalNetworkAccess = () => {
  const [granted, setGranted] = useState(true)
  useEffect(() => {
    if (!isNativeApp) return
    const check = () => void LocalNetwork.isGranted().then(result => setGranted(result.granted))
    check()
    const onVisible = () => document.visibilityState === "visible" && check()
    document.addEventListener("visibilitychange", onVisible)
    return () => document.removeEventListener("visibilitychange", onVisible)
  }, [])
  const request = () => void LocalNetwork.request().then(result => setGranted(result.granted))
  return { granted, request }
}
