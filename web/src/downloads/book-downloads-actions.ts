import { Api, BookDetailed, isNetworkError, isNotFoundError, UUID } from "@dewey/client"
import { BookDownload, BookDownloadsState, useBookDownloads } from "./book-downloads-store"
import type { OfflineBookFiles, StoredBook } from "./offline-book-files"
import { opfsOfflineBookFiles } from "./opfs-offline-book-files"

const offlineBookFiles: OfflineBookFiles = opfsOfflineBookFiles

const fileIds = (book: BookDetailed): UUID[] => [
  ...(book.coverID ? [book.coverID] : []),
  ...book.tracks.map(track => track.id),
]

// Only while the book is still listed: removing a download is how one in progress is cancelled.
const replaceEntry = (bookId: UUID, entry: BookDownload) =>
  useBookDownloads.setState(state =>
    state.entries[bookId] ? { entries: { ...state.entries, [bookId]: entry } } : state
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

const updateRecord = (id: UUID, patch: Partial<Omit<StoredBook, "files">>): boolean => {
  const entry = readyEntry(id)
  if (!entry) return false
  const updated = { ...entry, ...patch }
  replaceEntry(id, updated)
  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  const { state, bytes, ...stored } = updated
  offlineBookFiles.save(stored).catch(() => undefined)
  return true
}

const download = async (book: BookDetailed): Promise<void> => {
  useBookDownloads.setState(state => ({
    entries: { ...state.entries, [book.id]: { book, state: "downloading", progress: 0 } },
  }))
  try {
    const files = await offlineBookFiles.download(book, progress =>
      replaceEntry(book.id, { state: "downloading", book, progress })
    )
    await offlineBookFiles.save({ book, files })
    const { urls, bytes } = await offlineBookFiles.open(files)
    if (!useBookDownloads.getState().entries[book.id]) return offlineBookFiles.remove(files)
    useBookDownloads.setState(state => ({
      entries: { ...state.entries, [book.id]: { state: "ready", book, files, bytes } },
      urls: { ...state.urls, ...urls },
    }))
  } catch (error) {
    replaceEntry(book.id, { state: "error", book })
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

// The server cannot take the position while offline, so the download keeps it: the book resumes from it, and the next
// fetch of the book sends it before reading the server's copy.
const keepPosition = (id: UUID, positionMs: number): boolean => {
  const entry = readyEntry(id)
  return entry ? updateRecord(id, { book: { ...entry.book, positionMs }, unsyncedPosition: true }) : false
}

const positionSynced = (id: UUID) => {
  if (readyEntry(id)?.unsyncedPosition) updateRecord(id, { unsyncedPosition: undefined })
}

// A downloaded book stays playable without the server: offline, or after the server deleted it, the downloaded copy
// answers instead. The cover and tracks stay as downloaded either way: those are the files on disk, and a rescan can
// give the server new ids for them that nothing local resolves.
const fetchBook = async ({ libraryId, id }: { libraryId: UUID; id: UUID }): Promise<BookDetailed> => {
  await restore()
  try {
    const unsynced = readyEntry(id)
    if (unsynced?.unsyncedPosition) {
      const sent = unsynced.book.positionMs
      await Api.setBookProgress({ libraryId, id }, { positionMs: sent })
      // Playback may have kept a newer position while this one was on its way.
      if (readyEntry(id)?.book.positionMs === sent) positionSynced(id)
    }
    const book = await Api.getBook({ libraryId, id })
    const entry = readyEntry(id)
    if (!entry) return book
    const local = {
      ...book,
      coverID: entry.book.coverID,
      tracks: entry.book.tracks,
      positionMs: entry.unsyncedPosition ? entry.book.positionMs : book.positionMs,
    }
    updateRecord(id, { book: local, deletedOnServer: undefined })
    return local
  } catch (error) {
    const entry = readyEntry(id)
    if (!entry || !(isNetworkError(error) || isNotFoundError(error))) throw error
    if (isNotFoundError(error)) updateRecord(id, { deletedOnServer: true })
    return entry.book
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
  keepPosition,
  positionSynced,
  refresh,
  search,
  reset,
}
