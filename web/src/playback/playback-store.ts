import { create } from "zustand"
import { Chapter, NamedId, Track, UUID } from "@dewey/client"
import { PlaybackSnapshot } from "./audio-output"
import { trackStartMs } from "./sections"

export interface PlayingBook {
  libraryId: UUID
  id: UUID
  title: string
  durationMs: number
  authors: NamedId[]
  coverID: UUID | null
  tracks: Track[]
  chapters: Chapter[]
}

export interface SleepTimer {
  minutes: number | null
  endsAt: number | null
  afterChapter: boolean
}

export interface PlaybackState extends PlaybackSnapshot {
  book: PlayingBook | null
  trackIndex: number
  sleep: SleepTimer
}

export const NO_SLEEP: SleepTimer = { minutes: null, endsAt: null, afterChapter: false }

export const usePlayback = create<PlaybackState>(() => ({
  book: null,
  trackIndex: 0,
  paused: true,
  loading: false,
  currentTime: 0,
  duration: NaN,
  volume: 1,
  speed: 1,
  sleep: NO_SLEEP,
}))

export const playingPositionMs = ({
  book,
  trackIndex,
  currentTime,
}: Pick<PlaybackState, "book" | "trackIndex" | "currentTime">): number =>
  book ? trackStartMs(book.tracks, trackIndex) + currentTime * 1000 : 0
