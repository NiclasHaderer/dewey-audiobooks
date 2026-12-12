import { useAnimationFrame, useMotionValue } from "motion/react"
import { useEffect, useRef } from "react"
import { Book } from "@dewey/client"
import { useAppSettings } from "@dewey/queries/app-settings-queries"
import { wholeBookProgress } from "@dewey/state/app-settings"
import { playback, RESTART_THRESHOLD } from "./playback-actions"
import { PlaybackState, usePlayback } from "./playback-store"
import { seekTimeline, timeline } from "./timeline"
import { trackStartMs } from "./track-position"

export const useCanGoPrevious = () => usePlayback(s => s.trackIndex > 0 || s.currentTime > RESTART_THRESHOLD)

const useWholeBook = () => wholeBookProgress(useAppSettings().data)

// Scrubbable progress and its times as motion values, sampled per frame instead of per timeupdate. While scrubbing,
// the elapsed time follows the thumb, so it shows where letting go will seek to.
export const useSeekBar = () => {
  const wholeBook = useWholeBook()
  const progress = useMotionValue(0)
  const elapsed = useMotionValue(0)
  const duration = useMotionValue(0)
  const scrubbing = useRef(false)

  useAnimationFrame(() => {
    const now = timeline(wholeBook)
    duration.set(Number.isFinite(now.duration) && now.duration > 0 ? now.duration : 0)
    if (scrubbing.current) return
    progress.set(duration.get() ? now.position / duration.get() : 0)
    elapsed.set(now.position)
  })

  return {
    progress,
    elapsed,
    duration,
    scrub: (fraction: number) => {
      scrubbing.current = true
      progress.set(fraction)
      elapsed.set(fraction * duration.get())
    },
    scrubEnd: (fraction: number) => {
      progress.set(fraction)
      if (duration.get()) seekTimeline(wholeBook, fraction * duration.get())
      scrubbing.current = false
    },
  }
}

export const useVolume = () => {
  const level = usePlayback(s => s.volume)
  const audible = useRef(level || 1)

  useEffect(() => {
    if (level > 0) audible.current = level
  }, [level])

  return {
    level,
    set: playback.setVolume,
    toggleMute: () => playback.setVolume(level > 0 ? 0 : audible.current),
  }
}

// Live book-level progress: follows playback for the book that is playing, the cached position
// otherwise. The selectors keep books that are not playing from re-rendering on playback ticks,
// and whole seconds keep the playing one to one render per second.
const playing = (s: PlaybackState, book: Book) => s.book?.id === book.id && s.book.libraryId === book.libraryId

export const useBookProgress = (book: Book) => {
  const isCurrent = usePlayback(s => playing(s, book))
  const positionMs = usePlayback(s =>
    s.book && playing(s, book)
      ? trackStartMs(s.book.tracks, s.trackIndex) + Math.floor(s.currentTime) * 1000
      : book.positionMs
  )
  const finished = book.status === "FINISHED"

  return {
    finished,
    positionMs,
    remainingMs: Math.max(0, book.durationMs - positionMs),
    fraction: book.durationMs > 0 ? Math.min(1, positionMs / book.durationMs) : 0,
    inProgress: !finished && book.durationMs > 0 && (positionMs > 0 || isCurrent),
  }
}
