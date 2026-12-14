import { FC, ReactNode, useEffect } from "react"
import { useLocation, useSearch } from "wouter"
import { DeweyApiError } from "@dewey/client"
import { queryClient } from "@dewey/client/query-client"
import { queries } from "@dewey/queries/query-definitions"
import { usePreferences } from "@dewey/state/preferences"
import { withoutSearchParam } from "@dewey/utils/utils"
import { audio } from "./active-audio-output"
import { connectMediaSession } from "./media-session"
import { followBookEdits, playback } from "./playback-actions"
import { clearResume, syncCurrentProgress, writeResume } from "./playback-progress"
import { usePlaybackResume } from "./playback-resume"
import { playingPositionMs, usePlayback } from "./playback-store"
import { locateChapter, trackStartMs } from "./sections"

const PERSIST_INTERVAL = 15_000

const persistNow = () => {
  writeResume()
  void syncCurrentProgress()
}

const usePersistWhilePlaying = () => {
  const playing = usePlayback(s => !s.paused)

  useEffect(() => {
    if (!playing) return
    const timer = setInterval(persistNow, PERSIST_INTERVAL)
    return () => clearInterval(timer)
  }, [playing])
}

// A chapter can run on into the next file, so only a file end that is also a chapter end puts the book to sleep.
const onEnded = () => {
  const { book, trackIndex, sleep } = usePlayback.getState()
  if (!book) return
  const nextStartMs = trackStartMs(book.tracks, trackIndex + 1)
  const chapterEnds =
    trackIndex === book.tracks.length - 1 ||
    locateChapter(book, nextStartMs - 1).index !== locateChapter(book, nextStartMs).index
  if (sleep.afterChapter && chapterEnds) playback.cancelSleep()
  else playback.nextTrack()
}

// The position grows by a fraction of a second between updates while playing, more only for a seek. A seek past the
// end of the chapter is not the chapter running out, so the timer then waits for the end of the new one. The last
// update of a file can already reach the next chapter, and the end of a file is left to onEnded, which would otherwise
// load the next file after the pause here has already cleared the timer.
const NATURAL_STEP_MS = 5_000

const sleepAtChapterEnd = () =>
  usePlayback.subscribe((state, previous) => {
    const { book, sleep, paused, currentTime, duration } = state
    if (!sleep.afterChapter || !book || book !== previous.book || paused || currentTime >= duration) return
    const positionMs = playingPositionMs(state)
    const step = positionMs - playingPositionMs(previous)
    if (step <= 0 || step > NATURAL_STEP_MS) return
    if (locateChapter(book, positionMs).index === locateChapter(book, positionMs - step).index) return
    playback.setPlaying(false)
    playback.cancelSleep()
  })

const copyOutputState = () => usePlayback.setState(audio.snapshot())

const connectOutput = () => {
  // Events fired while disconnected were missed, so start from the output's current state.
  copyOutputState()
  const disconnect = [
    audio.subscribe(copyOutputState),
    audio.on("pause", persistNow),
    audio.on("seeked", persistNow),
    audio.on("ended", onEnded),
  ]
  window.addEventListener("pagehide", persistNow)
  return () => {
    disconnect.forEach(off => off())
    window.removeEventListener("pagehide", persistNow)
  }
}

const useApplyPreferences = () => {
  const volume = usePreferences(s => s.volume)
  const speed = usePreferences(s => s.playbackSpeed)

  useEffect(() => audio.setVolume(volume), [volume])
  useEffect(() => audio.setSpeed(speed), [speed])
}

const useSleepCountdown = () => {
  const endsAt = usePlayback(s => s.sleep.endsAt)

  useEffect(() => {
    if (!endsAt) return
    const timer = setTimeout(
      () => {
        playback.setPlaying(false)
        playback.cancelSleep()
      },
      Math.max(0, endsAt - Date.now())
    )
    return () => clearTimeout(timer)
  }, [endsAt])
}

let restoreAttempted = false

const useRestorePlayback = () => {
  const [path, navigate] = useLocation()
  const search = useSearch()

  useEffect(() => {
    if (restoreAttempted || usePlayback.getState().book) return
    restoreAttempted = true

    const clearPlayerParam = () => {
      if (new URLSearchParams(search).has("player"))
        navigate(withoutSearchParam(path, search, "player"), { replace: true })
    }

    const stored = usePlaybackResume.getState().resume
    if (!stored) return clearPlayerParam()

    queryClient
      .query(queries.books.detail(stored.libraryId, stored.bookId))
      .then(async book => {
        if (!(await playback.play(book, { at: stored.positionMs, autoplay: false }))) {
          clearResume()
          clearPlayerParam()
        }
      })
      .catch((error: unknown) => {
        if (error instanceof DeweyApiError && error.status === 404) clearResume()
        clearPlayerParam()
      })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
}

// Only the lifecycle lives here; actions stay on `playback` so non-React code can call them.
export const PlaybackProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useEffect(connectOutput, [])
  useEffect(connectMediaSession, [])
  useEffect(sleepAtChapterEnd, [])
  useEffect(followBookEdits, [])
  useApplyPreferences()
  usePersistWhilePlaying()
  useSleepCountdown()
  useRestorePlayback()
  return children
}
