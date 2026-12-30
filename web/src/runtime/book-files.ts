import type {
  AuthorDetailed,
  BookDetailed,
  ListeningSession,
  SeriesDetailed,
  UUID,
} from "@dewey/client/generated/models"

export type LocalUrls = Record<UUID, string>

export type BookRef = { libraryId: UUID; id: UUID }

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

// In the app the page only knows the position, because the app keeps and sends the rest itself.
export interface UnsyncedProgress {
  positionMs: number
  at?: string
  sessions?: ListeningSession[]
}

export interface StoredBook extends BookPeople {
  book: BookDetailed
  files: StoredFiles
  deletedOnServer?: boolean
  // Played offline and not taken by the server yet. It wins over the book's own position and status until the server
  // has it.
  unsynced?: UnsyncedProgress
}

export type BookRecord = Omit<StoredBook, "files">

// waiting says what for, in words for the user, while the download is not running.
export type OnProgress = (fraction: number, waiting?: string) => void

// A download that failed while no page was open is listed too, with a done that rejects.
export interface RunningDownload {
  record: StoredBook
  progress: number
  waiting?: string
  done: Promise<StoredBook>
  // Also clears what a failed download left behind.
  cancel: () => void
}

export type FileToFetch = { id: UUID; url: string; name: string; size: number }

export interface PlannedDownload {
  stored: StoredBook
  files: FileToFetch[]
  total: number
}

export interface OfflineBookFiles {
  supported: boolean
  download: (record: BookRecord, onProgress: OnProgress, signal: AbortSignal) => Promise<StoredBook>
  running: (onProgress: (bookId: UUID, ...update: Parameters<OnProgress>) => void) => Promise<RunningDownload[]>
  save: (stored: StoredBook) => Promise<void>
  load: () => Promise<StoredBook[]>
  open: (stored: StoredFiles) => Promise<OpenedFiles>
  remove: (stored: StoredFiles) => Promise<void>
  clearAll: () => Promise<void>
  availableBytes: () => Promise<number>
}

export type BookStorage = Omit<OfflineBookFiles, "download" | "running">
