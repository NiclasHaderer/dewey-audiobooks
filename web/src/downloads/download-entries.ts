import type { ProgressUpdate, UUID } from "@dewey/client"
import type { BookRecord, LocalUrls, OfflineBookFiles } from "@dewey/runtime/book-files"
import { BookDownload, ReadyDownload, useBookDownloads } from "./book-downloads-store"

export const replaceEntry = (entry: BookDownload, urls: LocalUrls = {}) =>
  useBookDownloads.setState(state => ({
    entries: { ...state.entries, [entry.book.id]: entry },
    urls: { ...state.urls, ...urls },
  }))

export const readyEntry = (id: UUID) => {
  const entry = useBookDownloads.getState().entries[id]
  return entry?.state === "ready" ? entry : undefined
}

export const showUnsynced = (bookId: UUID, unsynced: ProgressUpdate | undefined) => {
  const entry = readyEntry(bookId)
  if (entry) replaceEntry({ ...entry, unsynced })
}

export const readyEntries = (libraryId?: UUID) =>
  Object.values(useBookDownloads.getState().entries).filter(
    (entry): entry is ReadyDownload =>
      entry.state === "ready" && (libraryId === undefined || entry.book.libraryId === libraryId)
  )

export const saveEntry = (
  bookFiles: OfflineBookFiles,
  { book, files, authors, series, deletedOnServer }: ReadyDownload
) => {
  bookFiles.save({ book, files, authors, series, deletedOnServer }).catch(() => undefined)
}

export const updateRecord = (
  bookFiles: OfflineBookFiles,
  entry: ReadyDownload,
  patch: Partial<BookRecord>
): ReadyDownload => {
  const updated = { ...entry, ...patch }
  replaceEntry(updated)
  saveEntry(bookFiles, updated)
  return updated
}
