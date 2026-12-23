import type { UUID } from "@dewey/client"
import { planFiles } from "@dewey/downloads/download-plan"
import { host } from "../host"
import type { BookRecord, BookStorage, OpenedFiles, PlannedDownload, StoredBook } from "../offline-book-files"
import { BOOKS_DIR as ROOT, booksDir, RECORD, RECORD_COPY, writeRecord } from "./book-folder"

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

const inProgressWrites = new Map<string, Promise<unknown>>()

// Until the download settles, load() leaves its folder alone instead of removing it as one that never finished.
export const writing = <T>(dir: string, download: () => Promise<T>): Promise<T> => {
  const write = download()
  inProgressWrites.set(dir, write)
  return write.finally(() => inProgressWrites.delete(dir))
}

export const planDownload = async (record: BookRecord): Promise<PlannedDownload> => {
  if (!supported) throw new Error("Downloads are not supported in this browser")
  // Otherwise the browser may evict downloads when storage runs low. Asking again once decided is a no-op.
  await navigator.storage.persist().catch(() => false)
  return planFiles(record, host().server.url)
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

export const opfsBookStorage: BookStorage = {
  supported,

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

  // A cancelled download holds its file open until it settles, and an open file cannot be removed.
  clearAll: async () => {
    for (const location of [...opened.keys()]) close(location)
    if (!supported) return
    await Promise.allSettled([...inProgressWrites.values(), ...recordWrites.values()])
    await navigator.storage
      .getDirectory()
      .then(root => root.removeEntry(ROOT, { recursive: true }))
      .catch((error: unknown) => {
        if (!isNotFound(error)) throw error
      })
  },

  availableBytes: async () => {
    const { usage = 0, quota = 0 } = await navigator.storage.estimate()
    return Math.max(0, quota - usage)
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
