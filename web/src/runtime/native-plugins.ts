import { Capacitor, registerPlugin } from "@capacitor/core"
import type { UUID } from "@dewey/client"
import type { BuildManifest } from "@dewey/const"
import type { DownloadOutcome } from "@dewey/downloads/background-download-protocol"
import type { StoredBook } from "@dewey/downloads/offline-book-files"
import type { PlayingBook } from "@dewey/playback/playback-store"
import type { Renewal } from "./app-runtime"

export const isNativeApp = Capacitor.isNativePlatform()

interface AppStorePlugin {
  load: () => Promise<{ entries: Record<string, string> }>
  set: (options: { key: string; value: string | null }) => Promise<void>
  addListener(event: "change", listener: (change: { key: string; value: string | null }) => void): Promise<unknown>
}

export interface NativeTrack {
  uri: string
  stream: string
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

export interface NativeSnapshot {
  positionMs: number
  paused: boolean
  loading: boolean
  volume: number
  speed: number
  asleepAt: number | null
  asleepAfterChapter: boolean
}

export type NativePlayerEvent = "play" | "pause" | "seeked" | "ended" | "stopped" | "progress"

export type PlayStateOutcome = "sent" | "kept"

interface AudioPlugin {
  current: () => Promise<{ snapshot: NativeSnapshot; pageBook?: PlayingBook }>
  load: (options: { book: NativeBook; positionMs: number; autoplay: boolean }) => Promise<void>
  unload: (options: { sync: boolean }) => Promise<void>
  setPlaying: (options: { playing: boolean }) => Promise<void>
  seek: (options: { positionMs: number }) => Promise<void>
  setSpeed: (options: { speed: number }) => Promise<void>
  setVolume: (options: { volume: number }) => Promise<void>
  sleep: (options: { endsAt: number | null; afterChapter: boolean }) => Promise<void>
  addListener(
    event: "change",
    listener: (change: { snapshot: NativeSnapshot; event?: NativePlayerEvent; progress?: PlayStateOutcome }) => void
  ): Promise<unknown>
}

type BookRef = { libraryId: UUID; bookId: UUID }

interface BookFilesPlugin {
  download: (options: {
    dir: string
    title: string
    record: string
    files: { name: string; url: string; size: number }[]
  }) => Promise<void>
  running: () => Promise<{ downloads: { dir: string; record: string; progress: number }[] }>
  cancel: (options: { dir: string }) => Promise<void>
  save: (options: { dir: string; record: string }) => Promise<void>
  load: () => Promise<{ records: string[] }>
  open: (options: {
    dir: string
    names: Record<UUID, string>
  }) => Promise<{ paths: Record<UUID, string>; bytes: number }>
  remove: (options: { dir: string }) => Promise<void>
  clearAll: () => Promise<void>
  available: () => Promise<{ bytes: number }>
  retryWaiting: () => Promise<void>
  setPosition: (options: BookRef & { positionMs: number }) => Promise<{ outcome: PlayStateOutcome }>
  flushPosition: (options: BookRef) => Promise<void>
  addListener(event: "progress", listener: (event: { dir: string; progress: number }) => void): Promise<unknown>
  addListener(event: "outcome", listener: (event: DownloadOutcome<StoredBook>) => void): Promise<unknown>
  addListener(
    event: "position",
    listener: (event: { bookId: UUID; unsyncedPositionMs: number | null }) => void
  ): Promise<unknown>
}

interface SessionPlugin {
  renew: () => Promise<{ accessToken: string } | { failed: Exclude<Renewal, object> }>
}

interface WebBuildPlugin {
  install: (options: { origin: string } & BuildManifest) => Promise<{ path: string }>
}

interface LocalNetworkPlugin {
  isGranted: () => Promise<{ granted: boolean }>
  request: () => Promise<{ granted: boolean }>
}

export const native = {
  appStore: registerPlugin<AppStorePlugin>("AppStore"),
  audio: registerPlugin<AudioPlugin>("Audio"),
  bookFiles: registerPlugin<BookFilesPlugin>("BookFiles"),
  session: registerPlugin<SessionPlugin>("Session"),
  webBuild: registerPlugin<WebBuildPlugin>("WebBuild"),
  localNetwork: registerPlugin<LocalNetworkPlugin>("LocalNetwork"),
}
