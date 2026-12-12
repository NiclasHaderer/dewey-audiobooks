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
  // Played offline and not taken by the server yet. It wins over book.positionMs until the server has it.
  unsyncedPositionMs?: number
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
