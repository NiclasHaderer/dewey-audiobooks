import { appSettings, wholeBookProgress } from "@dewey/state/app-settings"
import { audio } from "./active-audio-output"
import { playback } from "./playback-actions"
import { bookPositionMs } from "./playback-progress"
import { usePlayback } from "./playback-store"
import { locateChapter } from "./sections"

// The seek bar, its times and the lock screen share one timeline: the playing chapter, or with the whole book progress
// setting, the whole book.
export const timeline = (wholeBook: boolean): { position: number; duration: number } => {
  const { book } = usePlayback.getState()
  if (!book) return { position: audio.currentTime(), duration: audio.duration() }
  const positionMs = bookPositionMs()
  if (wholeBook) return { position: positionMs / 1000, duration: book.durationMs / 1000 }
  const { chapter } = locateChapter(book, positionMs)
  return { position: (positionMs - chapter.startMs) / 1000, duration: (chapter.endMs - chapter.startMs) / 1000 }
}

export const seekTimeline = (wholeBook: boolean, seconds: number) => {
  const { book } = usePlayback.getState()
  if (!book) return
  const startMs = wholeBook ? 0 : locateChapter(book, bookPositionMs()).chapter.startMs
  playback.seekBook(startMs + seconds * 1000)
}

export const wholeBookSetting = () => wholeBookProgress(appSettings.stored())
