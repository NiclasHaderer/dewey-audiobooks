import { Api, AuthorDetailed, BookDetailed, isNetworkError, isNotFoundError, UUID } from "@dewey/client"
import { BookDownload, ReadyDownload, useBookDownloads } from "./book-downloads-store"
import type {
  BookPeople,
  BookRecord,
  LocalUrls,
  OfflineBookFiles,
  PlayState,
  PlayStateChange,
  StoredBook,
} from "./offline-book-files"
import { opfsOfflineBookFiles } from "./opfs-offline-book-files"

const offlineBookFiles: OfflineBookFiles = opfsOfflineBookFiles

type BookRef = { libraryId: UUID; id: UUID }

// Only while the book is still listed: removing a download is how one in progress is cancelled.
const replaceEntry = (entry: BookDownload, urls: LocalUrls = {}) =>
  useBookDownloads.setState(state =>
    state.entries[entry.book.id]
      ? { entries: { ...state.entries, [entry.book.id]: entry }, urls: { ...state.urls, ...urls } }
      : state
  )

const readyEntry = (id: UUID) => {
  const entry = useBookDownloads.getState().entries[id]
  return entry?.state === "ready" ? entry : undefined
}

const readyEntries = (libraryId?: UUID) =>
  Object.values(useBookDownloads.getState().entries).filter(
    (entry): entry is ReadyDownload =>
      entry.state === "ready" && (libraryId === undefined || entry.book.libraryId === libraryId)
  )

// The server derives the status from what it stores, so until it has the kept play state, its status is stale too.
const localBook = ({ book, unsynced }: ReadyDownload): BookDetailed => {
  if (!unsynced) return book
  const positionMs = unsynced.positionMs ?? book.positionMs
  const status = unsynced.finished ? "FINISHED" : positionMs > 0 ? "IN_PROGRESS" : "UNPLAYED"
  return { ...book, positionMs, status }
}

const updateRecord = (entry: ReadyDownload, patch: Partial<BookRecord>): ReadyDownload => {
  const updated = { ...entry, ...patch }
  replaceEntry(updated)
  const { book, files, authors, series, deletedOnServer, unsynced } = updated
  offlineBookFiles.save({ book, files, authors, series, deletedOnServer, unsynced }).catch(() => undefined)
  return updated
}

// A snapshot that fails to load keeps its previous version, so a refresh that loses the connection loses nothing.
const fetchEach = async <T extends { id: UUID }>(
  ids: { id: UUID }[],
  fetch: (id: UUID) => Promise<T>,
  previous: T[]
): Promise<T[]> => {
  const results = await Promise.allSettled(ids.map(({ id }) => fetch(id)))
  return results.flatMap((result, index) => {
    if (result.status === "fulfilled") return [result.value]
    return previous.filter(entry => entry.id === ids[index].id)
  })
}

// Like the cover, a photo stays as downloaded: a new one on the server has no local copy.
const localPhoto = (author: AuthorDetailed, { files, authors }: ReadyDownload) =>
  [author.imageID, authors.find(previous => previous.id === author.id)?.imageID].find(id => id && id in files.names) ??
  null

const fetchPeople = async (
  { libraryId, authors, series }: BookDetailed,
  previous?: ReadyDownload
): Promise<BookPeople> => {
  const [authorSnapshots, seriesSnapshots] = await Promise.all([
    fetchEach(authors, id => Api.getAuthor({ libraryId, id }), previous?.authors ?? []),
    fetchEach(series, id => Api.getSeries({ libraryId, id }), previous?.series ?? []),
  ])
  return {
    authors: authorSnapshots.map(author => ({
      ...author,
      imageID: previous ? localPhoto(author, previous) : author.imageID,
      books: [],
      series: [],
    })),
    series: seriesSnapshots.map(entry => ({ ...entry, books: [] })),
  }
}

// Books by the same author each keep a copy of the photo, and removing one revokes its URL, so another download that
// still has a copy supplies it.
const sharedCopies = async ({ book, files }: ReadyDownload) => {
  const others = readyEntries().filter(
    other => other.book.id !== book.id && Object.keys(other.files.names).some(id => id in files.names)
  )
  return Promise.all(
    others.map(async other => ({
      bookId: other.book.id,
      urls: (await offlineBookFiles.open(other.files).catch(() => undefined))?.urls ?? {},
    }))
  )
}

// Removing the entry is how a download is cancelled, so one that settles without its entry is not reported.
const finish = async (book: BookDetailed, done: Promise<StoredBook>): Promise<void> => {
  try {
    const stored = await done
    const { urls, bytes } = await offlineBookFiles.open(stored.files)
    if (!useBookDownloads.getState().entries[book.id]) return offlineBookFiles.remove(stored.files)
    replaceEntry({ ...stored, state: "ready", bytes }, urls)
  } catch (error) {
    if (!useBookDownloads.getState().entries[book.id]) return
    replaceEntry({ state: "error", book })
    throw error
  }
}

const showProgress = (bookId: UUID, progress: number) => {
  const entry = useBookDownloads.getState().entries[bookId]
  if (entry?.state === "downloading") replaceEntry({ ...entry, progress })
}

let restoring: Promise<void> | undefined

// A download whose files cannot be read stays listed without local URLs, so it streams from the server until a later
// start can read them again. Without storage at all, nothing is listed, and books still load from the server.
// Downloads still running go first: until they are known, their folders look like downloads that never finished.
const restore = (): Promise<void> =>
  (restoring ??= (async () => {
    for (const { record, progress, done } of await offlineBookFiles.running(showProgress).catch(() => [])) {
      const { book } = record
      useBookDownloads.setState(state => ({
        entries: { [book.id]: { state: "downloading", book, progress }, ...state.entries },
      }))
      finish(book, done).catch(() => undefined)
    }
    for (const stored of await offlineBookFiles.load().catch(() => [])) {
      const opened = await offlineBookFiles.open(stored.files).catch(() => undefined)
      const entry: ReadyDownload = { ...stored, state: "ready", bytes: opened?.bytes }
      useBookDownloads.setState(state => ({
        entries: { [stored.book.id]: entry, ...state.entries },
        urls: { ...state.urls, ...opened?.urls },
      }))
    }
  })())

// The server keeps the position and the finished mark apart: marking a book keeps its position, and writing a position
// clears the mark. So a position replaces what is pending, and a mark is added to it.
const merge = (pending: PlayState | undefined, change: PlayStateChange): PlayState =>
  "positionMs" in change ? change : { ...pending, ...change }

// The position goes first, since writing it clears the finished mark.
const send = async (ref: BookRef, { positionMs, finished }: PlayState) => {
  if (positionMs !== undefined) await Api.setBookProgress(ref, { positionMs })
  if (finished !== undefined) await Api.setBookFinished(ref, { finished })
}

const flush = async (ref: BookRef) => {
  const pending = readyEntry(ref.id)?.unsynced
  if (!pending) return
  await send(ref, pending)
  // A newer change may have come in while this one was on its way.
  const entry = readyEntry(ref.id)
  if (entry?.unsynced === pending) updateRecord(entry, { unsynced: undefined })
}

export const bookDownloads = {
  supported: offlineBookFiles.supported,
  localBook,

  download: async (book: BookDetailed): Promise<void> => {
    useBookDownloads.setState(state => ({
      entries: { ...state.entries, [book.id]: { book, state: "downloading", progress: 0 } },
    }))
    const stored = fetchPeople(book).then(people =>
      offlineBookFiles.download({ book, ...people }, progress => showProgress(book.id, progress))
    )
    await finish(book, stored)
  },

  remove: async (bookId: UUID): Promise<void> => {
    const entry = useBookDownloads.getState().entries[bookId]
    if (!entry) return
    const shared = entry.state === "ready" ? await sharedCopies(entry) : []
    useBookDownloads.setState(state => {
      const entries = { ...state.entries }
      const urls = { ...state.urls }
      delete entries[bookId]
      if (entry.state === "ready") for (const id of Object.keys(entry.files.names)) delete urls[id]
      for (const copy of shared) if (entries[copy.bookId]) Object.assign(urls, copy.urls)
      return { entries, urls }
    })
    if (entry.state === "downloading") await offlineBookFiles.cancel(bookId)
    if (entry.state === "ready") await offlineBookFiles.remove(entry.files)
  },

  // The server cannot take a position or finished mark while offline, so a downloaded book keeps it: the book shows
  // and resumes from it, and the next fetch of the book sends it before reading the server's copy.
  // The change is pending before it is sent, so one that fails later cannot overwrite a newer one.
  changePlayState: async (book: BookRef, change: PlayStateChange): Promise<"sent" | "kept"> => {
    const entry = readyEntry(book.id)
    if (!entry) {
      await send(book, change)
      return "sent"
    }
    replaceEntry({ ...entry, unsynced: merge(entry.unsynced, change) })
    try {
      await flush(book)
      return "sent"
    } catch {
      const kept = readyEntry(book.id)
      if (kept) updateRecord(kept, {})
      return "kept"
    }
  },

  // A downloaded book stays playable without the server: offline, or after the server deleted it, the downloaded copy
  // answers instead. The cover and tracks stay as downloaded either way: those are the files on disk, and a rescan can
  // give the server new ids for them that nothing local resolves.
  fetchBook: async ({ libraryId, id }: BookRef, { withPeople = false } = {}): Promise<BookDetailed> => {
    await restore()
    try {
      await flush({ libraryId, id })
      const book = await Api.getBook({ libraryId, id })
      const previous = readyEntry(id)
      if (!previous) return book
      const people = withPeople ? await fetchPeople(book, previous) : {}
      const entry = readyEntry(id)
      if (!entry) return book
      const { coverID, tracks } = entry.book
      return localBook(
        updateRecord(entry, { ...people, book: { ...book, coverID, tracks }, deletedOnServer: undefined })
      )
    } catch (error) {
      const entry = readyEntry(id)
      if (!entry || !(isNetworkError(error) || isNotFoundError(error))) throw error
      return localBook(isNotFoundError(error) ? updateRecord(entry, { deletedOnServer: true }) : entry)
    }
  },

  refresh: async (): Promise<void> => {
    await restore()
    await Promise.allSettled(readyEntries().map(({ book }) => bookDownloads.fetchBook(book, { withPeople: true })))
  },

  downloaded: async (libraryId?: UUID): Promise<ReadyDownload[]> => {
    await restore()
    return readyEntries(libraryId)
  },

  reset: async (): Promise<void> => {
    useBookDownloads.setState(useBookDownloads.getInitialState(), true)
    await offlineBookFiles.clearAll()
  },
}
