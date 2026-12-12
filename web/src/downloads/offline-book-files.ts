import type { BookDetailed, UUID } from "@dewey/client"

export type LocalUrls = Record<UUID, string>

export interface StoredFiles {
  dir: string
  names: Record<UUID, string>
}

export interface OpenedFiles {
  urls: LocalUrls
  bytes: number
}

export interface StoredBook {
  book: BookDetailed
  files: StoredFiles
  deletedOnServer?: boolean
  // book.positionMs was played offline and the server has not taken it yet.
  unsyncedPosition?: boolean
}

export interface OfflineBookFiles {
  supported: boolean
  download: (book: BookDetailed, onProgress: (fraction: number) => void) => Promise<StoredFiles>
  save: (stored: StoredBook) => Promise<void>
  load: () => Promise<StoredBook[]>
  open: (stored: StoredFiles) => Promise<OpenedFiles>
  remove: (stored: StoredFiles) => Promise<void>
  clearAll: () => Promise<void>
}
