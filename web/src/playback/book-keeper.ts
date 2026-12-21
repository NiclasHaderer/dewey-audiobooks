import { isNativeApp } from "@dewey/runtime/native-plugins"
import { appKeeper } from "./app-keeper"
import { pageKeeper } from "./page-keeper"
import type { PlayingBook, SleepTimer } from "./playback-store"

// Saves a book's progress and resume point and runs its sleep timer. In the app the native player does this, because it
// plays on without the page. Not part of the runtime, because that would be a circular import.
export interface BookKeeper {
  connect: () => () => void
  // Whether a book came back.
  restore: () => Promise<boolean>
  started: (book: PlayingBook) => void
  // Called before the audio moves on, while its position still belongs to the stopped book. Without sync the stored
  // position stays untouched.
  stopped: (book: PlayingBook | null, sync: boolean) => void
  sleep: (sleep: SleepTimer) => void
  reset: () => void
}

export const keeper: BookKeeper = isNativeApp ? appKeeper : pageKeeper
