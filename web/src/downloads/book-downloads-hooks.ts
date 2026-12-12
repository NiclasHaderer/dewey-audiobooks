import { UUID } from "@dewey/client"
import { coverStreamUrl } from "@dewey/client/media-urls"
import { useOnline } from "@dewey/hooks/online-status"
import { isUUID } from "@dewey/utils/utils"
import { useBookDownloads } from "./book-downloads-store"

export const useCoverSrc = () => {
  const urls = useBookDownloads(state => state.urls)
  return (id: string | null | undefined): string | undefined => {
    if (!id) return undefined
    // For edits, it can also be a data url or a http url
    if (!isUUID(id)) return id
    return urls[id] ?? coverStreamUrl(id)
  }
}

export const useBookDownload = (bookId: UUID) => useBookDownloads(state => state.entries[bookId])

export const useCanPlay = (bookId: UUID) => {
  const online = useOnline()
  const downloaded = useBookDownloads(state => state.entries[bookId]?.state === "ready")
  return online || downloaded
}
