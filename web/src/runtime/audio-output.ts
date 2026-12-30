import type { PlayingBook, SleepTimer } from "@dewey/playback/playback-store"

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

export type PlaybackEvent = "play" | "pause" | "seeked" | "ended" | "failed" | "stopped" | "synced" | "kept"

export interface AudioOutput {
  positionMs: () => number
  setPlaying: (shouldPlay: boolean) => void
  load: (book: PlayingBook, positionMs: number, autoplay: boolean) => void
  seek: (positionMs: number) => void
  // Without sync the stored position stays untouched.
  unload: (sync: boolean) => void
  setSpeed: (speed: number) => void
  setVolume: (level: number) => void
  snapshot: () => PlaybackSnapshot
  subscribe: (onChange: () => void) => () => void
  on: (event: PlaybackEvent, handler: () => void) => () => void
}
