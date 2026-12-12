import { authorizationHeader, renewedAuthorizationHeader, DeweyApiError, Track, unwrap, UUID } from "@dewey/client"
import { coverStreamUrl, trackStreamUrl } from "@dewey/client/media-urls"
import { slug } from "@dewey/utils/utils"
import type { OfflineBookFiles, OpenedFiles, StoredBook, StoredFiles } from "./offline-book-files"
import type { WorkerJob, WorkerReply } from "./opfs-file-writer-protocol"

const ROOT = "books"
const RECORD = "book.json"
const RECORD_COPY = "book.json.copy"

const nameFor = (label: string, id: UUID) => `${slug(label)}--${id}`

const trackFileName = (track: Track) => nameFor(`${String(track.trackNr).padStart(2, "0")} ${track.title}`, track.id)

const supported =
  typeof navigator !== "undefined" &&
  typeof navigator.storage?.getDirectory === "function" &&
  typeof Worker !== "undefined"

const opened = new Map<string, OpenedFiles>()

const close = (dir: string) => {
  Object.values(opened.get(dir)?.urls ?? {}).forEach(url => URL.revokeObjectURL(url))
  opened.delete(dir)
}

const inProgressWrites = new Set<string>()

type Outcome = "done" | "unauthorized"

let worker: Worker | undefined
let nextRequestId = 1
const pending = new Map<
  number,
  { resolve: (outcome: Outcome) => void; reject: (error: Error) => void; onProgress: (fraction: number) => void }
>()

const fileWriter = () => {
  if (worker) return worker
  worker = new Worker(new URL("./opfs-file-writer.worker.ts", import.meta.url), { type: "module" })
  worker.addEventListener("message", (event: MessageEvent<WorkerReply>) => {
    const reply = event.data
    const request = pending.get(reply.id)
    if (!request) return
    if (reply.type === "progress") return request.onProgress(reply.fraction)
    pending.delete(reply.id)
    if (reply.type === "error") request.reject(new Error(reply.error))
    else request.resolve(reply.type)
  })
  return worker
}

const ask = (request: WorkerJob, onProgress: (fraction: number) => void): Promise<Outcome> => {
  const id = nextRequestId++
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject, onProgress })
    fileWriter().postMessage({ ...request, id })
  })
}

const booksDir = async (create: boolean) =>
  navigator.storage.getDirectory().then(root => root.getDirectoryHandle(ROOT, { create }))

const downloadFile = async (
  dir: string,
  name: string,
  url: string,
  onProgress: (fraction: number) => void
): Promise<void> => {
  const request = { url, dir: [ROOT, dir], name }
  const outcome = await ask({ ...request, authorization: await unwrap(authorizationHeader()) }, onProgress)
  if (outcome === "done") return

  const retry = await ask({ ...request, authorization: await unwrap(renewedAuthorizationHeader()) }, onProgress)
  if (retry !== "done") throw new DeweyApiError({ success: false, error: "Session expired", status: 401 })
}

// A sync access handle is exclusive, so two writes of the same record at once would fail. They queue per folder.
const recordWrites = new Map<string, Promise<unknown>>()

const isNotFound = (error: unknown) => error instanceof DOMException && error.name === "NotFoundError"

const readRecord = async (dir: FileSystemDirectoryHandle): Promise<StoredBook | "missing" | undefined> => {
  let missing = true
  for (const name of [RECORD, RECORD_COPY]) {
    try {
      const file = await dir.getFileHandle(name).then(handle => handle.getFile())
      missing = false
      return JSON.parse(await file.text()) as StoredBook
    } catch (error) {
      if (!isNotFound(error)) missing = false
    }
  }
  return missing ? "missing" : undefined
}

export const opfsOfflineBookFiles: OfflineBookFiles = {
  supported,

  download: async (book, authors, onProgress) => {
    if (!supported) throw new Error("Downloads are not supported in this browser")
    // Otherwise the browser may evict downloads when storage runs low. Asking again once decided is a no-op.
    await navigator.storage.persist().catch(() => false)
    const stored: StoredFiles = { dir: nameFor(book.title, book.id), names: {} }
    inProgressWrites.add(stored.dir)

    const saveFile = async (id: UUID, name: string, url: string, onFileProgress: (fraction: number) => void) => {
      await downloadFile(stored.dir, name, url, onFileProgress)
      stored.names[id] = name
    }

    try {
      if (book.coverID)
        await saveFile(book.coverID, nameFor("cover", book.coverID), coverStreamUrl(book.coverID), () => {})
      for (const { name, imageID } of authors)
        if (imageID) await saveFile(imageID, nameFor(name, imageID), coverStreamUrl(imageID), () => {})

      const totalDuration = book.tracks.reduce((sum, track) => sum + track.durationMs, 0) || 1
      let doneFraction = 0
      for (const track of book.tracks) {
        const weight = track.durationMs / totalDuration
        await saveFile(track.id, trackFileName(track), trackStreamUrl(track.id), inFile =>
          onProgress(doneFraction + weight * inFile)
        )
        doneFraction += weight
        onProgress(doneFraction)
      }
      return stored
    } finally {
      inProgressWrites.delete(stored.dir)
    }
  },

  open: async stored => {
    const cached = opened.get(stored.dir)
    if (cached) return cached

    const dir = await booksDir(false).then(books => books.getDirectoryHandle(stored.dir))
    const files: OpenedFiles = { urls: {}, bytes: 0 }
    for (const [id, name] of Object.entries(stored.names)) {
      const file = await dir.getFileHandle(name).then(handle => handle.getFile())
      files.urls[id as UUID] = URL.createObjectURL(file)
      files.bytes += file.size
    }
    opened.set(stored.dir, files)
    return files
  },

  // A record write in flight holds its file open, which would make removing the folder fail.
  remove: async stored => {
    close(stored.dir)
    await recordWrites.get(stored.dir)
    await booksDir(false)
      .then(books => books.removeEntry(stored.dir, { recursive: true }))
      .catch(() => undefined)
  },

  clearAll: async () => {
    for (const location of [...opened.keys()]) close(location)
    if (!supported) return
    await Promise.all(recordWrites.values())
    await navigator.storage
      .getDirectory()
      .then(root => root.removeEntry(ROOT, { recursive: true }))
      .catch(() => undefined)
  },

  // The record is written twice, copy first, so a write cut off halfway always leaves one whole version to load.
  save: stored => {
    const { dir } = stored.files
    const text = JSON.stringify(stored)
    const write = (recordWrites.get(dir) ?? Promise.resolve()).then(async () => {
      for (const name of [RECORD_COPY, RECORD]) {
        const outcome = await ask({ dir: [ROOT, dir], name, text }, () => {})
        if (outcome !== "done") throw new Error(`Could not save ${name}`)
      }
    })
    recordWrites.set(
      dir,
      write.catch(() => undefined)
    )
    return write
  },

  // The record is written once every file is in, so a folder without one is a download that never finished.
  load: async () => {
    if (!supported) return []
    const books = await booksDir(true)
    const loaded: StoredBook[] = []
    for await (const [name, handle] of books.entries()) {
      if (handle.kind !== "directory" || inProgressWrites.has(name)) continue
      const record = await readRecord(handle)
      if (record === "missing") await books.removeEntry(name, { recursive: true }).catch(() => undefined)
      else if (record) loaded.push(record)
    }
    return loaded
  },
}
