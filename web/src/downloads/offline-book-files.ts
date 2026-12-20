import type { AuthorDetailed, BookDetailed, SeriesDetailed, UUID } from "@dewey/client"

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
  // Changed offline and not taken by the server yet. It wins over the book's own position and status until the server
  // has it.
  unsynced?: PlayState
}

export interface PlayState {
  positionMs?: number
  finished?: boolean
}

export type PlayStateChange = { positionMs: number } | { finished: boolean }

export type BookRecord = Omit<StoredBook, "files">

export type RunningDownload = { record: StoredBook; progress: number; done: Promise<StoredBook>; cancel: () => void }

export type FileToFetch = { id: UUID; url: string; name: string; size: number }

export interface PlannedDownload {
  stored: StoredBook
  files: FileToFetch[]
  total: number
}

export interface OfflineBookFiles {
  supported: boolean
  download: (record: BookRecord, onProgress: (fraction: number) => void, signal: AbortSignal) => Promise<StoredBook>
  running: (onProgress: (bookId: UUID, fraction: number) => void) => Promise<RunningDownload[]>
  save: (stored: StoredBook) => Promise<void>
  load: () => Promise<StoredBook[]>
  open: (stored: StoredFiles) => Promise<OpenedFiles>
  remove: (stored: StoredFiles) => Promise<void>
  clearAll: () => Promise<void>
  availableBytes: () => Promise<number>
}

export type BookDownloader = Pick<OfflineBookFiles, "download" | "running"> & {
  supported: boolean
  cancelAll: () => Promise<void>
}

export type BookStorage = Omit<OfflineBookFiles, "download" | "running">
