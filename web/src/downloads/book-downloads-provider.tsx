import { FC, ReactNode, useEffect } from "react"
import { isOnline, subscribeOnline } from "@dewey/hooks/online-status"
import { bookDownloads } from "./book-downloads-actions"

const refresh = () => void bookDownloads.refresh()

// Coming back to the app also counts, for a server that went away while no request noticed.
const refreshWhenVisible = () => {
  if (document.visibilityState === "visible") refresh()
}

export const BookDownloadsProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useEffect(() => {
    refresh()
    document.addEventListener("visibilitychange", refreshWhenVisible)
    const unsubscribe = subscribeOnline(() => {
      if (isOnline()) refresh()
    })
    return () => {
      document.removeEventListener("visibilitychange", refreshWhenVisible)
      unsubscribe()
    }
  }, [])
  return children
}
