import type { PlayingBook, SleepTimer } from "./playback-store"

// Positions are the book's, across all of its files.
export interface PlaybackSnapshot {
  positionMs: number
  paused: boolean
  loading: boolean
  volume: number
  speed: number
  // Only from an output that runs the sleep timer itself.
  sleep?: SleepTimer
}

// "ended" is the end of the book.
export type PlaybackEvent = "play" | "pause" | "seeked" | "ended" | "stopped" | "synced" | "kept"

export interface MediaControls {
  setActionHandler: (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => void
  setMetadata: (metadata: MediaMetadataInit | null) => void
  setPlaybackState: (state: MediaSessionPlaybackState) => void
  setPositionState: (state: MediaPositionState) => void
}

export interface LoadedBook {
  book: PlayingBook
  srcs: string[]
}

export interface AudioOutput {
  positionMs: () => number
  setPlaying: (shouldPlay: boolean) => void
  load: (loaded: LoadedBook, positionMs: number, autoplay: boolean) => void
  seek: (positionMs: number) => void
  // Without sync the stored position stays untouched.
  unload: (sync: boolean) => void
  setSpeed: (speed: number) => void
  setVolume: (level: number) => void
  snapshot: () => PlaybackSnapshot
  subscribe: (onChange: () => void) => () => void
  on: (event: PlaybackEvent, handler: () => void) => () => void
}
