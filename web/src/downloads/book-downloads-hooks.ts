import { Capacitor } from "@capacitor/core"
import { useEffect, useState } from "react"
import { UUID } from "@dewey/client"
import { coverStreamUrl } from "@dewey/client/media-urls"
import { useOnline } from "@dewey/hooks/online-status"
import { isUUID } from "@dewey/utils/utils"
import { bookDownloads } from "./book-downloads-actions"
import { useBookDownloads } from "./book-downloads-store"

export const useAvailableBytes = (refreshKey: unknown) => {
  const [bytes, setBytes] = useState<number>()
  useEffect(() => {
    void bookDownloads.availableBytes().then(setBytes)
  }, [refreshKey])
  return bytes
}

export const useCoverSrc = () => {
  const urls = useBookDownloads(state => state.urls)
  return (id: string | null | undefined): string | undefined => {
    if (!id) return undefined
    // For edits, it can also be a data url or a http url
    if (!isUUID(id)) return id
    // In the app, downloads are file:// URLs, which a page can't load. Capacitor leaves all other URLs as they are.
    return Capacitor.convertFileSrc(urls[id] ?? coverStreamUrl(id))
  }
}

export const useBookDownload = (bookId: UUID) => useBookDownloads(state => state.entries[bookId])

export const useCanPlay = (bookId: UUID) => {
  const online = useOnline()
  const downloaded = useBookDownloads(state => state.entries[bookId]?.state === "ready")
  return online || downloaded
}
