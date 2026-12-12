import { FC, ReactNode, useEffect } from "react"
import { useEvent } from "@dewey/hooks/use-event"
import { bookDownloads } from "./book-downloads-actions"

const REFRESH_INTERVAL = 15 * 60_000

export const BookDownloadsProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useEffect(() => {
    void bookDownloads.refresh()
    const timer = setInterval(() => void bookDownloads.refresh(), REFRESH_INTERVAL)
    return () => clearInterval(timer)
  }, [])
  useEvent(window, "online", () => void bookDownloads.refresh())
  return children
}
