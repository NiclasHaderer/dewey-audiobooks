import { UUID } from "@dewey/client"
import { runtime } from "@dewey/runtime"
import { BookDownload, ReadyDownload, useBookDownloads } from "./book-downloads-store"
import type { BookRecord, LocalUrls } from "./offline-book-files"

export const replaceEntry = (entry: BookDownload, urls: LocalUrls = {}) =>
  useBookDownloads.setState(state => ({
    entries: { ...state.entries, [entry.book.id]: entry },
    urls: { ...state.urls, ...urls },
  }))

export const readyEntry = (id: UUID) => {
  const entry = useBookDownloads.getState().entries[id]
  return entry?.state === "ready" ? entry : undefined
}

export const readyEntries = (libraryId?: UUID) =>
  Object.values(useBookDownloads.getState().entries).filter(
    (entry): entry is ReadyDownload =>
      entry.state === "ready" && (libraryId === undefined || entry.book.libraryId === libraryId)
  )

export const updateRecord = (entry: ReadyDownload, patch: Partial<BookRecord>): ReadyDownload => {
  const updated = { ...entry, ...patch }
  replaceEntry(updated)
  const { book, files, authors, series, deletedOnServer, unsyncedPositionMs } = updated
  runtime.bookFiles.save({ book, files, authors, series, deletedOnServer, unsyncedPositionMs }).catch(() => undefined)
  return updated
}
