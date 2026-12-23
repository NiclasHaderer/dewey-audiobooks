import { create } from "zustand"
import type { BookDetailed, UUID } from "@dewey/client"
import type { LocalUrls, StoredBook } from "@dewey/runtime/book-files"

export type ReadyDownload = StoredBook & { state: "ready"; bytes?: number }

export type BookDownload =
  | { state: "downloading"; book: BookDetailed; progress: number; waiting?: string }
  | { state: "error"; book: BookDetailed; error: string }
  | ReadyDownload

export interface BookDownloadsState {
  entries: Record<UUID, BookDownload>
  // Blob URLs by track or cover id. Reading a file from disk is async, so they are created up front and kept here
  // for playback and covers to look up synchronously, without knowing which book a file belongs to.
  urls: LocalUrls
}

// Each finished download keeps its record next to its files, and every start loads the downloads from there.
export const useBookDownloads = create<BookDownloadsState>()(() => ({ entries: {}, urls: {} }))

export const localUrl = (id: UUID): string | undefined => useBookDownloads.getState().urls[id]
