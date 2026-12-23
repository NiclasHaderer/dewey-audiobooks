import { create } from "zustand"
import type { Chapter, ImagePreview, NamedId, Track, UUID } from "@dewey/client"
import type { PlaybackSnapshot } from "@dewey/runtime/audio-output"

export interface PlayingBook {
  libraryId: UUID
  id: UUID
  title: string
  durationMs: number
  authors: NamedId[]
  coverID: UUID | null
  coverPreview: ImagePreview | null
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
  sleep: SleepTimer
}

export const NO_SLEEP: SleepTimer = { minutes: null, endsAt: null, afterChapter: false }

export const usePlayback = create<PlaybackState>(() => ({
  book: null,
  positionMs: 0,
  paused: true,
  loading: false,
  volume: 1,
  speed: 1,
  sleep: NO_SLEEP,
}))
