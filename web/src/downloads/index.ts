import { UUID } from "@dewey/client"
import { coverStreamUrl } from "@dewey/client/media-urls"
import { localUrl } from "./book-downloads-store"

export const coverSrc = (id: UUID): string => localUrl(id) ?? coverStreamUrl(id)

export { bookDownloads } from "./book-downloads-actions"
export { BookDownloadsProvider } from "./book-downloads-provider"
export * from "./book-downloads-hooks"
export { localUrl, useBookDownloads, type BookDownload } from "./book-downloads-store"
export { offlineLibrary } from "./offline-library"
