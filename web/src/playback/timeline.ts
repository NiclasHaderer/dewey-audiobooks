import { appSettings, wholeBookProgress } from "@dewey/state/app-settings"
import { audio } from "./active-audio-output"
import { playback } from "./playback-actions"
import { usePlayback } from "./playback-store"
import { trackStartMs } from "./track-position"

// The seek bar, its times and the lock screen share one timeline: the playing track, or with the whole book progress
// setting, the whole book.
export const timeline = (wholeBook: boolean): { position: number; duration: number } => {
  const { book, trackIndex } = usePlayback.getState()
  const { currentTime, duration } = audio.snapshot()
  if (!wholeBook || !book) return { position: currentTime, duration }
  return { position: trackStartMs(book.tracks, trackIndex) / 1000 + currentTime, duration: book.durationMs / 1000 }
}

export const seekTimeline = (wholeBook: boolean, seconds: number) =>
  wholeBook ? playback.seekBook(seconds * 1000) : playback.seek(seconds)

export const wholeBookSetting = () => wholeBookProgress(appSettings.stored())
