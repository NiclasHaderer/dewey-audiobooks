import { registerPlugin } from "@capacitor/core"
import type { ProgressUpdate, UUID } from "@dewey/client"
import type { PlayingBook, SleepTimer } from "@dewey/playback/playback-store"
import type { LocalNetwork, Theme } from "../app-runtime"
import type { PlaybackSnapshot } from "../audio-output"

export interface NativeTrack {
  uri: string
  durationMs: number
}

export interface NativeChapter {
  startMs: number
  endMs: number
  title: string
}

export interface NativeBook {
  libraryId: UUID
  id: UUID
  title: string
  artist: string
  artwork?: string
  skipBackMs: number
  skipForwardMs: number
  restartMs: number
  tracks: NativeTrack[]
  chapters: NativeChapter[]
  // The page's own copy. The player only keeps it, for the next page to show.
  pageBook: PlayingBook
}

export type NativePlayerEvent = "play" | "pause" | "seeked" | "ended" | "stopped" | "progress"

export type PlayStateOutcome = "sent" | "kept"

interface AudioPlugin {
  current: () => Promise<{ snapshot: Required<PlaybackSnapshot>; pageBook?: PlayingBook }>
  load: (options: { book: NativeBook; positionMs: number; autoplay: boolean }) => Promise<void>
  unload: (options: { sync: boolean }) => Promise<void>
  setPlaying: (options: { playing: boolean }) => Promise<void>
  seek: (options: { positionMs: number }) => Promise<void>
  setSpeed: (options: { speed: number }) => Promise<void>
  setVolume: (options: { volume: number }) => Promise<void>
  sleep: (sleep: SleepTimer) => Promise<void>
  addListener(
    event: "change",
    listener: (change: {
      snapshot: Required<PlaybackSnapshot>
      event?: NativePlayerEvent
      progress?: PlayStateOutcome
    }) => void
  ): Promise<unknown>
}

type BookRef = { libraryId: UUID; bookId: UUID }

type DownloadProgress = { dir: string; progress: number; waiting?: string }

// The app keeps the progress itself, so it comes next to the page's record instead of in it.
export type NativeStoredBook = { record: string; unsynced?: ProgressUpdate }

interface BookFilesPlugin {
  download: (options: {
    dir: string
    title: string
    record: string
    files: { name: string; url: string; size: number }[]
    wifiOnly: boolean
  }) => Promise<void>
  running: () => Promise<{ downloads: (DownloadProgress & { record: string })[] }>
  settled: (options: { dir: string }) => Promise<NativeStoredBook>
  restart: (options: { wifiOnly: boolean }) => Promise<void>
  save: (options: { dir: string; record: string }) => Promise<void>
  load: () => Promise<{ books: NativeStoredBook[] }>
  open: (options: {
    dir: string
    names: Record<UUID, string>
  }) => Promise<{ paths: Record<UUID, string>; bytes: number }>
  remove: (options: { dir: string }) => Promise<void>
  clearAll: () => Promise<void>
  available: () => Promise<{ bytes: number }>
  addListener(event: "progress", listener: (event: DownloadProgress) => void): Promise<unknown>
}

interface PlayStatesPlugin {
  setPosition: (options: BookRef & { positionMs: number }) => Promise<{ outcome: PlayStateOutcome }>
  flush: (options: { bookId: UUID }) => Promise<void>
  flushAll: () => Promise<{ sent: number }>
  addListener(
    event: "change",
    listener: (change: { bookId: UUID; unsynced: ProgressUpdate | null }) => void
  ): Promise<unknown>
}

interface LaunchScreenPlugin {
  hide: () => Promise<void>
}

interface AppearancePlugin {
  setTheme: (options: { theme: Theme }) => Promise<void>
}

interface CoversPlugin {
  clear: () => Promise<void>
}

export const native = {
  appearance: registerPlugin<AppearancePlugin>("Appearance"),
  launchScreen: registerPlugin<LaunchScreenPlugin>("LaunchScreen"),
  audio: registerPlugin<AudioPlugin>("Audio"),
  bookFiles: registerPlugin<BookFilesPlugin>("BookFiles"),
  playStates: registerPlugin<PlayStatesPlugin>("PlayStates"),
  localNetwork: registerPlugin<LocalNetwork>("LocalNetwork"),
  covers: registerPlugin<CoversPlugin>("Covers"),
}
