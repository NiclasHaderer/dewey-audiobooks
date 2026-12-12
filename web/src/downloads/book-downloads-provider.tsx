import { FC, ReactNode, useEffect } from "react"
import { useEvent } from "@dewey/hooks/use-event"
import { bookDownloads } from "./book-downloads-actions"

const refresh = () => void bookDownloads.refresh()

// The server can be out of reach while the network is up, so "online" never fires. Coming back to the app is the
// next moment a position played meanwhile can reach it.
const refreshWhenVisible = () => {
  if (document.visibilityState === "visible") refresh()
}

export const BookDownloadsProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useEffect(() => {
    refresh()
    document.addEventListener("visibilitychange", refreshWhenVisible)
    return () => document.removeEventListener("visibilitychange", refreshWhenVisible)
  }, [])
  useEvent(window, "online", refresh)
  return children
}
