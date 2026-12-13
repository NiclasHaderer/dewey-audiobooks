import { authorizationHeader, renewedAuthorizationHeader, DeweyApiError, Track, unwrap, UUID } from "@dewey/client"
import { coverStreamUrl, trackStreamUrl } from "@dewey/client/media-urls"
import { slug } from "@dewey/utils/utils"
import { backgroundDownloads, FileToFetch } from "./background-downloads"
import { BOOKS_DIR as ROOT, booksDir, RECORD, RECORD_COPY, writeFile, writeRecord } from "./book-folder"
import type { OfflineBookFiles, OpenedFiles, StoredBook } from "./offline-book-files"

const nameFor = (label: string, id: UUID) => `${slug(label)}--${id}`

const trackFileName = (track: Track) => nameFor(`${String(track.trackNr).padStart(2, "0")} ${track.title}`, track.id)

const supported =
  typeof navigator !== "undefined" &&
  typeof navigator.storage?.getDirectory === "function" &&
  typeof FileSystemFileHandle !== "undefined" &&
  "createWritable" in FileSystemFileHandle.prototype

const opened = new Map<string, OpenedFiles>()

const close = (dir: string) => {
  Object.values(opened.get(dir)?.urls ?? {}).forEach(url => URL.revokeObjectURL(url))
  opened.delete(dir)
}

const inProgressWrites = new Set<string>()

const PROGRESS_STEP = 0.01

const downloadFile = async (
  dir: FileSystemDirectoryHandle,
  name: string,
  url: string,
  onChunk: (bytes: number) => void,
  signal: AbortSignal
): Promise<void> => {
  const fetchWith = (authorization: string) => fetch(url, { headers: { Authorization: authorization }, signal })
  let response = await fetchWith(await unwrap(authorizationHeader()))
  if (response.status === 401) {
    await response.body?.cancel()
    response = await fetchWith(await unwrap(renewedAuthorizationHeader()))
  }
  if (response.status === 401) throw new DeweyApiError({ success: false, error: "Session expired", status: 401 })
  if (!response.ok || !response.body) throw new Error(`The server answered with ${response.status}`)

  const counted = new TransformStream<Uint8Array, Uint8Array>({
    transform: (chunk, controller) => {
      onChunk(chunk.byteLength)
      controller.enqueue(chunk)
    },
  })
  await writeFile(dir, name, response.body.pipeThrough(counted))
}

// Writes of one record queue, so an older one cannot land after a newer one.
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

  download: async (record, onProgress, signal) => {
    if (!supported) throw new Error("Downloads are not supported in this browser")
    // Otherwise the browser may evict downloads when storage runs low. Asking again once decided is a no-op.
    await navigator.storage.persist().catch(() => false)
    const { book, authors } = record
    const image = (label: string, id: UUID, size: number) => ({
      id,
      name: nameFor(label, id),
      url: coverStreamUrl(id),
      size,
    })
    // The server sends an image's size whenever it sends its id.
    const files: FileToFetch[] = [
      ...(book.coverID ? [image("cover", book.coverID, book.coverSizeBytes!)] : []),
      ...authors.flatMap(({ name, imageID, imageSizeBytes }) =>
        imageID ? [image(name, imageID, imageSizeBytes!)] : []
      ),
      ...book.tracks.map(track => ({
        id: track.id,
        name: trackFileName(track),
        url: trackStreamUrl(track.id),
        size: track.sizeBytes,
      })),
    ]
    const total = files.reduce((sum, { size }) => sum + size, 0)
    // A cancelled background download clears its folder only once the worker gets to it, which can be after the book
    // was downloaded again, so each attempt writes a folder of its own, which also names its background fetch.
    const stored: StoredBook = {
      ...record,
      files: {
        dir: `${nameFor(book.title, book.id)}--${crypto.randomUUID()}`,
        names: Object.fromEntries(files.map(({ id, name }) => [id, name])),
      },
    }
    const { dir } = stored.files
    inProgressWrites.add(dir)

    try {
      if (await backgroundDownloads.available())
        return await backgroundDownloads.start(
          stored,
          files,
          total,
          await unwrap(renewedAuthorizationHeader()),
          onProgress,
          signal
        )

      const folder = await booksDir(true).then(books => books.getDirectoryHandle(dir, { create: true }))
      let downloaded = 0
      let reported = 0
      const count = (bytes: number) => {
        downloaded += bytes
        const fraction = total > 0 ? Math.min(1, downloaded / total) : 0
        if (fraction - reported < PROGRESS_STEP) return
        reported = fraction
        onProgress(fraction)
      }
      for (const { name, url } of files) await downloadFile(folder, name, url, count, signal)
      await opfsOfflineBookFiles.save(stored)
      return stored
    } finally {
      inProgressWrites.delete(dir)
    }
  },

  running: async onProgress =>
    (await backgroundDownloads.running(onProgress)).map(({ done, ...running }) => {
      const { dir } = running.record.files
      inProgressWrites.add(dir)
      return { ...running, done: done.finally(() => inProgressWrites.delete(dir)) }
    }),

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
    await backgroundDownloads.cancelAll()
    await Promise.all(recordWrites.values())
    await navigator.storage
      .getDirectory()
      .then(root => root.removeEntry(ROOT, { recursive: true }))
      .catch(() => undefined)
  },

  // Only into a folder that still exists, so a save that lands after the folder was removed fails instead of bringing
  // it back.
  save: stored => {
    const { dir } = stored.files
    const write = (recordWrites.get(dir) ?? Promise.resolve()).then(async () =>
      writeRecord(await booksDir(false).then(books => books.getDirectoryHandle(dir)), stored)
    )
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
