import { Api, AuthorDetailed, BookDetailed, isNetworkError, isNotFoundError, UUID } from "@dewey/client"
import { runtime } from "@dewey/runtime"
import type { BookPeople, BookRef, StoredBook } from "@dewey/runtime/book-files"
import { useBookDownloads } from "./book-downloads-store"
import type { ReadyDownload } from "./book-downloads-store"
import { readyEntries, readyEntry, replaceEntry, updateRecord } from "./download-entries"

// The server derives the status from the position it stores, so until it has the kept one, its status is stale too.
const localBook = ({ book, unsynced }: ReadyDownload): BookDetailed => {
  if (!unsynced) return book
  const { positionMs } = unsynced
  return { ...book, positionMs, status: positionMs > 0 ? "IN_PROGRESS" : "UNPLAYED" }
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
const localPhoto = (author: AuthorDetailed, { files, authors }: ReadyDownload): Pick<AuthorDetailed, "image"> => {
  const kept = [author, authors.find(previous => previous.id === author.id)].find(
    version => version?.image && version.image.id in files.names
  )
  return { image: kept?.image ?? null }
}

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
      ...(previous ? localPhoto(author, previous) : {}),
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
      urls: (await runtime.bookFiles.open(other.files).catch(() => undefined))?.urls ?? {},
    }))
  )
}

// Each download runs under its own controller, so a cancelled one is dropped even when the book was downloaded again
// before it settled. A failed one keeps its controller, because aborting it clears what it left behind.
const attempts = new Map<UUID, AbortController>()

const begin = (bookId: UUID) => {
  attempts.get(bookId)?.abort()
  const attempt = new AbortController()
  attempts.set(bookId, attempt)
  return attempt.signal
}

const finish = async (book: BookDetailed, done: Promise<StoredBook>, signal: AbortSignal): Promise<boolean> => {
  try {
    const stored = await done
    const { urls, bytes } = await runtime.bookFiles.open(stored.files)
    if (signal.aborted) {
      await runtime.bookFiles.remove(stored.files)
      return false
    }
    attempts.delete(book.id)
    replaceEntry({ ...stored, state: "ready", bytes }, urls)
    return true
  } catch (error) {
    if (signal.aborted) return false
    replaceEntry({ state: "error", book, error: (error as Error).message })
    throw error
  }
}

const showProgress = (bookId: UUID, progress: number, waiting?: string) => {
  const entry = useBookDownloads.getState().entries[bookId]
  if (entry?.state === "downloading") replaceEntry({ ...entry, progress, waiting })
}

let restoring: Promise<void> | undefined

// A download whose files cannot be read stays listed without local URLs, so it streams from the server until a later
// start can read them again. Without storage at all, nothing is listed, and books still load from the server.
// Downloads still running go first: until they are known, their folders look like downloads that never finished.
const restore = (): Promise<void> =>
  (restoring ??= (async () => {
    const running = await runtime.bookFiles.running(showProgress).catch(() => [])
    for (const { record, progress, waiting, done, cancel } of running) {
      const { book } = record
      useBookDownloads.setState(state => ({
        entries: { [book.id]: { state: "downloading", book, progress, waiting }, ...state.entries },
      }))
      const signal = begin(book.id)
      signal.addEventListener("abort", cancel)
      finish(book, done, signal).catch(() => undefined)
    }
    for (const stored of await runtime.bookFiles.load().catch(() => [])) {
      const opened = await runtime.bookFiles.open(stored.files).catch(() => undefined)
      const entry: ReadyDownload = { ...stored, state: "ready", bytes: opened?.bytes }
      useBookDownloads.setState(state => ({
        entries: { [stored.book.id]: entry, ...state.entries },
        urls: { ...state.urls, ...opened?.urls },
      }))
    }
  })())

const flush = (ref: BookRef) => runtime.playStates.flush(ref)

export const bookDownloads = {
  get supported() {
    return runtime.bookFiles.supported
  },
  localBook,
  availableBytes: () => runtime.bookFiles.availableBytes(),

  download: async (book: BookDetailed): Promise<boolean> => {
    useBookDownloads.setState(state => ({
      entries: { ...state.entries, [book.id]: { book, state: "downloading", progress: 0 } },
    }))
    const signal = begin(book.id)
    const stored = fetchPeople(book).then(people =>
      runtime.bookFiles.download({ book, ...people }, (...update) => showProgress(book.id, ...update), signal)
    )
    return finish(book, stored, signal)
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
    if (entry.state === "ready") await runtime.bookFiles.remove(entry.files)
    else attempts.get(bookId)?.abort()
  },

  setPosition: (book: BookRef, positionMs: number) => runtime.playStates.setPosition(book, positionMs),

  // Only positions wait offline. A finished mark goes after the book's kept position, which would clear it otherwise.
  setFinished: async (book: BookRef, finished: boolean) => {
    await flush(book)
    await Api.setBookFinished(book, { finished })
  },

  // A downloaded book stays playable without the server: offline, or after the server deleted it, the downloaded copy
  // answers instead. The cover and tracks stay as downloaded either way: those are the files on disk, and a rescan can
  // give the server new ids for them that nothing local resolves.
  fetchBook: async ({ libraryId, id }: BookRef, { withPeople = false } = {}): Promise<BookDetailed> => {
    await restore()
    try {
      // A position the server refuses must not keep the book from opening.
      await flush({ libraryId, id }).catch((error: unknown) => {
        if (isNetworkError(error)) throw error
      })
      const book = await Api.getBook({ libraryId, id })
      const previous = readyEntry(id)
      if (!previous) return book
      const people = withPeople ? await fetchPeople(book, previous) : {}
      const entry = readyEntry(id)
      if (!entry) return book
      const { tracks } = entry.book
      const { cover } = book.cover?.id === entry.book.cover?.id ? book : entry.book
      return localBook(
        updateRecord(runtime.bookFiles, entry, {
          ...people,
          book: { ...book, cover, tracks },
          deletedOnServer: undefined,
        })
      )
    } catch (error) {
      const entry = readyEntry(id)
      if (!entry || !(isNetworkError(error) || isNotFoundError(error))) throw error
      return localBook(
        isNotFoundError(error) ? updateRecord(runtime.bookFiles, entry, { deletedOnServer: true }) : entry
      )
    }
  },

  refresh: async (): Promise<void> => {
    await restore()
    await runtime.playStates.flushAll().catch(() => undefined)
    await Promise.allSettled(readyEntries().map(({ book }) => bookDownloads.fetchBook(book, { withPeople: true })))
  },

  downloaded: async (libraryId?: UUID): Promise<ReadyDownload[]> => {
    await restore()
    return readyEntries(libraryId)
  },

  reset: async (): Promise<void> => {
    for (const attempt of attempts.values()) attempt.abort()
    useBookDownloads.setState(useBookDownloads.getInitialState(), true)
    await runtime.bookFiles.clearAll()
  },
}
