import { Api, BookDetailed, isNetworkError, isNotFoundError, UUID } from "@dewey/client"
import { BookDownload, BookDownloadsState, ReadyDownload, useBookDownloads } from "./book-downloads-store"
import type { LocalUrls, OfflineBookFiles, StoredBook } from "./offline-book-files"
import { opfsOfflineBookFiles } from "./opfs-offline-book-files"

const offlineBookFiles: OfflineBookFiles = opfsOfflineBookFiles

type BookRef = { libraryId: UUID; id: UUID }

const fileIds = (book: BookDetailed): UUID[] => [
  ...(book.coverID ? [book.coverID] : []),
  ...book.tracks.map(track => track.id),
]

// Only while the book is still listed: removing a download is how one in progress is cancelled.
const replaceEntry = (entry: BookDownload, urls: LocalUrls = {}) =>
  useBookDownloads.setState(state =>
    state.entries[entry.book.id]
      ? { entries: { ...state.entries, [entry.book.id]: entry }, urls: { ...state.urls, ...urls } }
      : state
  )

const withoutBook = (state: BookDownloadsState, book: BookDetailed): Partial<BookDownloadsState> => {
  const entries = { ...state.entries }
  const urls = { ...state.urls }
  delete entries[book.id]
  for (const id of fileIds(book)) delete urls[id]
  return { entries, urls }
}

const readyEntry = (id: UUID) => {
  const entry = useBookDownloads.getState().entries[id]
  return entry?.state === "ready" ? entry : undefined
}

const readyBooks = () =>
  Object.values(useBookDownloads.getState().entries)
    .filter(entry => entry.state === "ready")
    .map(entry => entry.book)

// The server derives the play state from the position it stores, so until it has the kept one, its status is stale too.
const localBook = (entry: ReadyDownload): BookDetailed =>
  entry.unsyncedPositionMs === undefined
    ? entry.book
    : { ...entry.book, positionMs: entry.unsyncedPositionMs, status: "IN_PROGRESS" }

const updateRecord = (entry: ReadyDownload, patch: Partial<Omit<StoredBook, "files">>): ReadyDownload => {
  const updated = { ...entry, ...patch }
  replaceEntry(updated)
  const { book, files, deletedOnServer, unsyncedPositionMs } = updated
  offlineBookFiles.save({ book, files, deletedOnServer, unsyncedPositionMs }).catch(() => undefined)
  return updated
}

const download = async (book: BookDetailed): Promise<void> => {
  useBookDownloads.setState(state => ({
    entries: { ...state.entries, [book.id]: { book, state: "downloading", progress: 0 } },
  }))
  try {
    const files = await offlineBookFiles.download(book, progress =>
      replaceEntry({ state: "downloading", book, progress })
    )
    await offlineBookFiles.save({ book, files })
    const { urls, bytes } = await offlineBookFiles.open(files)
    if (!useBookDownloads.getState().entries[book.id]) return offlineBookFiles.remove(files)
    replaceEntry({ state: "ready", book, files, bytes }, urls)
  } catch (error) {
    replaceEntry({ state: "error", book })
    throw error
  }
}

const remove = async (bookId: UUID): Promise<void> => {
  const entry = useBookDownloads.getState().entries[bookId]
  if (!entry) return
  useBookDownloads.setState(state => withoutBook(state, entry.book))
  if (entry.state === "ready") await offlineBookFiles.remove(entry.files)
}

let restoring: Promise<void> | undefined

// A download whose files cannot be read stays listed without local URLs, so it streams from the server until a later
// start can read them again. Without storage at all, nothing is listed, and books still load from the server.
const restore = (): Promise<void> =>
  (restoring ??= (async () => {
    for (const stored of await offlineBookFiles.load().catch(() => [])) {
      const opened = await offlineBookFiles.open(stored.files).catch(() => undefined)
      useBookDownloads.setState(state => ({
        entries: { [stored.book.id]: { ...stored, state: "ready", bytes: opened?.bytes }, ...state.entries },
        urls: { ...state.urls, ...opened?.urls },
      }))
    }
  })())

// For when the server took a position some other way, such as a reset or marking the book finished.
const clearPosition = (id: UUID) => {
  const entry = readyEntry(id)
  if (entry?.unsyncedPositionMs !== undefined) updateRecord(entry, { unsyncedPositionMs: undefined })
}

const send = async ({ libraryId, id }: BookRef, positionMs: number) => {
  const pending = readyEntry(id)?.unsyncedPositionMs
  await Api.setBookProgress({ libraryId, id }, { positionMs })
  // Playback may have kept a newer position while this one was on its way.
  if (readyEntry(id)?.unsyncedPositionMs === pending) clearPosition(id)
}

// The server cannot take the position while offline, so a downloaded book keeps it: the book resumes from it, and the
// next fetch of the book sends it before reading the server's copy.
const sendPosition = async (book: BookRef, positionMs: number): Promise<"sent" | "kept"> => {
  try {
    await send(book, positionMs)
    return "sent"
  } catch (error) {
    const entry = readyEntry(book.id)
    if (!entry) throw error
    updateRecord(entry, { unsyncedPositionMs: positionMs })
    return "kept"
  }
}

// A downloaded book stays playable without the server: offline, or after the server deleted it, the downloaded copy
// answers instead. The cover and tracks stay as downloaded either way: those are the files on disk, and a rescan can
// give the server new ids for them that nothing local resolves.
const fetchBook = async ({ libraryId, id }: BookRef): Promise<BookDetailed> => {
  await restore()
  try {
    const pending = readyEntry(id)?.unsyncedPositionMs
    if (pending !== undefined) await send({ libraryId, id }, pending)
    const book = await Api.getBook({ libraryId, id })
    const entry = readyEntry(id)
    if (!entry) return book
    const { coverID, tracks } = entry.book
    return localBook(updateRecord(entry, { book: { ...book, coverID, tracks }, deletedOnServer: undefined }))
  } catch (error) {
    const entry = readyEntry(id)
    if (!entry || !(isNetworkError(error) || isNotFoundError(error))) throw error
    return localBook(isNotFoundError(error) ? updateRecord(entry, { deletedOnServer: true }) : entry)
  }
}

const refresh = async (): Promise<void> => {
  await restore()
  await Promise.allSettled(readyBooks().map(fetchBook))
}

const search = (query: string): BookDetailed[] => {
  const needle = query.trim().toLowerCase()
  if (!needle) return []
  const matches = (value: string) => value.toLowerCase().includes(needle)
  return readyBooks().filter(
    book =>
      matches(book.title) ||
      book.authors.some(author => matches(author.name)) ||
      book.narrators.some(matches) ||
      book.series.some(series => matches(series.title))
  )
}

const reset = async (): Promise<void> => {
  useBookDownloads.setState(useBookDownloads.getInitialState(), true)
  await offlineBookFiles.clearAll()
}

export const bookDownloads = {
  supported: offlineBookFiles.supported,
  download,
  remove,
  fetchBook,
  sendPosition,
  clearPosition,
  refresh,
  search,
  reset,
}
