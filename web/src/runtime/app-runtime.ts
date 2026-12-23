import type { BookRef, OfflineBookFiles } from "@dewey/downloads/offline-book-files"
import type { AudioOutput } from "@dewey/playback/audio-output"

export interface PlayStates {
  // "sent" once the server has the position, "kept" while a downloaded book waits to send it.
  setPosition: (book: BookRef, positionMs: number) => Promise<"sent" | "kept">
  flush: (book: BookRef) => Promise<void>
}

// Everything that works differently in the browser and in the app.
export interface AppRuntime {
  // Runs before the page is shown.
  start: () => Promise<void>
  audio: AudioOutput
  bookFiles: OfflineBookFiles
  playStates: PlayStates
}
