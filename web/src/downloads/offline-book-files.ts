import type { Author, AuthorDetailed, BookDetailed, SeriesDetailed, UUID } from "@dewey/client"

export type LocalUrls = Record<UUID, string>

export interface StoredFiles {
  dir: string
  names: Record<UUID, string>
}

export interface OpenedFiles {
  urls: LocalUrls
  bytes: number
}

// The book's authors and series as the server last described them, so their pages open offline. Their own book lists
// are left empty: offline they list the downloaded books instead.
export interface BookPeople {
  authors: AuthorDetailed[]
  series: SeriesDetailed[]
}

export interface StoredBook extends BookPeople {
  book: BookDetailed
  files: StoredFiles
  deletedOnServer?: boolean
  // Played offline and not taken by the server yet. It wins over book.positionMs until the server has it.
  unsyncedPositionMs?: number
}

export interface OfflineBookFiles {
  supported: boolean
  download: (book: BookDetailed, authors: Author[], onProgress: (fraction: number) => void) => Promise<StoredFiles>
  save: (stored: StoredBook) => Promise<void>
  load: () => Promise<StoredBook[]>
  open: (stored: StoredFiles) => Promise<OpenedFiles>
  remove: (stored: StoredFiles) => Promise<void>
  clearAll: () => Promise<void>
}
