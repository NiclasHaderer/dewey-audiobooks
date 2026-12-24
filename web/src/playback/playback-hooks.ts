import { cancelFrame, frame, useMotionValue } from "motion/react"
import { useEffect, useRef } from "react"
import { Book } from "@dewey/client"
import { useAppSettings } from "@dewey/queries/app-settings-queries"
import { wholeBookProgress } from "@dewey/state/app-settings"
import { playback, previousChapter } from "./playback-actions"
import { PlaybackState, usePlayback } from "./playback-store"
import { locateChapter } from "./sections"
import { seekTimeline, timeline } from "./timeline"

const MIN_STEP_MS = 16
// Keeps the elapsed seconds from visibly lagging in chapters so long that the bar takes seconds per pixel.
const MAX_STEP_MS = 250

// How long the bar takes to move by one pixel of a track that is trackPixels wide.
const barStepMs = (durationSeconds: number, speed: number, trackPixels: number): number =>
  Math.min(MAX_STEP_MS, Math.max(MIN_STEP_MS, (durationSeconds * 1000) / speed / trackPixels))

const useWholeBook = () => wholeBookProgress(useAppSettings().data)

// The playing book's chapter the position is in, -1 while nothing plays.
export const usePlayingChapter = (): number =>
  usePlayback(s => (s.book ? locateChapter(s.book, s.positionMs).index : -1))

export const useHasNextChapter = (): boolean => {
  const count = usePlayback(s => s.book?.chapters.length ?? 0)
  return usePlayingChapter() < count - 1
}

export const useCanGoPrevious = (): boolean =>
  usePlayback(s => !!s.book && previousChapter(s.book, s.positionMs) !== undefined)

// Scrubbable progress and its times as motion values. While scrubbing, the elapsed time follows the thumb, so it shows
// where letting go will seek to.
//
// Every write repaints the player for as long as a book plays. So playback is sampled only as often as the bar visibly
// moves, and not at all while paused, when only a seek or another book can move it.
export const useSeekBar = (enabled: boolean) => {
  const wholeBook = useWholeBook()
  const progress = useMotionValue(0)
  const elapsed = useMotionValue(0)
  const duration = useMotionValue(0)
  const scrubbing = useRef(false)

  useEffect(() => {
    if (!enabled) return
    let timer: ReturnType<typeof setTimeout> | undefined
    // A write between two frames reaches the screen a frame late, so the samples run at the start of one.
    const schedule = () => frame.update(sample)
    const sample = () => {
      clearTimeout(timer)
      const now = timeline(wholeBook)
      duration.set(Number.isFinite(now.duration) && now.duration > 0 ? now.duration : 0)
      if (!scrubbing.current) {
        progress.set(duration.get() ? now.position / duration.get() : 0)
        elapsed.set(now.position)
      }
      const { book, paused, speed } = usePlayback.getState()
      if (book && !paused) {
        // Not innerWidth, because it makes the browser update all styles first, in the same frame the player opens.
        timer = setTimeout(schedule, barStepMs(now.duration, speed, screen.width * window.devicePixelRatio))
      }
    }
    sample()
    const unsubscribe = usePlayback.subscribe(schedule)
    return () => {
      clearTimeout(timer)
      cancelFrame(sample)
      unsubscribe()
    }
  }, [enabled, wholeBook, progress, elapsed, duration])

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
    s.book && playing(s, book) ? Math.floor(s.positionMs / 1000) * 1000 : book.positionMs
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
