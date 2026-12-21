import { isNativeApp } from "@dewey/runtime/native-plugins"
import { appKeeper } from "./app-keeper"
import { pageKeeper } from "./page-keeper"
import type { PlayingBook, SleepTimer } from "./playback-store"

// What keeps a book going between the page's actions: its progress on the server, where to resume it, its sleep timer
// and its media controls. The page does all of it in the browser. In the app the player does, as it plays on without a
// page. Not part of the runtime because both call the playback actions, which use the runtime themselves.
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
