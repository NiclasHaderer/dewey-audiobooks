import type { ProgressUpdate, UUID } from "@dewey/client"
import { isNotFound, supported, writeFile } from "./book-folder"

export interface UnsentPosition {
  libraryId: UUID
  progress: ProgressUpdate
}

const DIR = "positions"

const fileName = (bookId: UUID) => `${bookId}.json`

const positions = new Map<UUID, UnsentPosition>()

// Changes of the files queue, so an older one cannot land after a newer one.
let changes: Promise<unknown> = Promise.resolve()

const onRoot = (change: (root: FileSystemDirectoryHandle) => Promise<unknown>) => {
  if (!supported) return Promise.resolve()
  const done = changes.then(() => navigator.storage.getDirectory()).then(change)
  changes = done.catch(() => undefined)
  return done
}

const onDisk = (change: (dir: FileSystemDirectoryHandle) => Promise<unknown>) =>
  onRoot(root => root.getDirectoryHandle(DIR, { create: true }).then(change))

let read: Promise<unknown> | undefined

const readAll = async (dir: FileSystemDirectoryHandle) => {
  for await (const [name, handle] of dir.entries()) {
    if (handle.kind !== "file") continue
    try {
      const bookId = name.replace(/\.json$/, "") as UUID
      const position = JSON.parse(await (await handle.getFile()).text()) as UnsentPosition
      // The one in memory is newer.
      if (!positions.has(bookId)) positions.set(bookId, position)
    } catch {
      // A file that cannot be read counts as none, and the next position of the book replaces it
    }
  }
}

/**
 * The positions the server does not have yet, in one file per book like in the Android app. Each is in memory too,
 * because a page that closes has no time to read a file before it sends one. Browsers that cannot store files, which
 * includes every address without HTTPS except localhost, only have the memory.
 */
export const unsentPositions = {
  bookIds: () => [...positions.keys()],

  get: (bookId: UUID) => positions.get(bookId),

  set: (bookId: UUID, position: UnsentPosition) => {
    positions.set(bookId, position)
    void onDisk(dir => writeFile(dir, fileName(bookId), new Blob([JSON.stringify(position)]).stream()))
  },

  remove: (bookId: UUID) => {
    positions.delete(bookId)
    void onDisk(dir => dir.removeEntry(fileName(bookId)))
  },

  // Fails if the files stay, because the next user would send them as their own.
  clear: async () => {
    positions.clear()
    await onRoot(root => root.removeEntry(DIR, { recursive: true })).catch((error: unknown) => {
      if (!isNotFound(error)) throw error
    })
  },

  // Only once per page, because another tab may still be writing its positions. Taken over from there, they would be
  // old by the time this page sends them and deletes their files.
  load: async () => {
    read ??= onDisk(readAll)
    await changes
  },
}
