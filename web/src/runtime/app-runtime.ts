import type { StoredValues } from "@dewey/client/app-storage"
import type { BookRef, OfflineBookFiles } from "@dewey/downloads/offline-book-files"
import type { AudioOutput } from "@dewey/playback/audio-output"

export interface PlayStates {
  // "sent" once the server has the position, "kept" while a downloaded book waits to send it.
  setPosition: (book: BookRef, positionMs: number) => Promise<"sent" | "kept">
  flush: (book: BookRef) => Promise<void>
}

export type Renewal = { accessToken: string } | "failed" | "offline"

// Everything that works differently in the browser and in the app. Whatever has to go on while no page runs, playing a
// book with its progress and sleep timer, downloading, renewing the session, lives in the app's native side, so its
// runtime only passes the page's calls on.
export interface AppRuntime {
  // Runs before anything reads the stores.
  start: () => Promise<void>
  storage: StoredValues
  audio: AudioOutput
  bookFiles: OfflineBookFiles
  playStates: PlayStates
  renewSession: () => Promise<Renewal>
}
