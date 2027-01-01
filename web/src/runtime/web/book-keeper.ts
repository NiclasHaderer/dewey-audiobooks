import { toast } from "sonner"
import { create } from "zustand"
import { persist } from "zustand/middleware"
import type { UUID } from "@dewey/client"
import { isNotFoundError } from "@dewey/client/api-error"
import { persistKey } from "@dewey/client/persistence"
import { PlayingBook, usePlayback } from "@dewey/playback/playback-store"
import { locateChapter } from "@dewey/playback/sections"
import type { BookKeeper } from "../book-keeper"
import { host } from "../host"
import { webAudioOutput } from "./audio-output"
import { createListeningSessionTracker } from "./listening-session-tracker"
import { connectMediaSession } from "./media-session"
import { webPlayStates } from "./play-states"

const PERSIST_INTERVAL = 15_000

interface Resume {
  libraryId: UUID
  bookId: UUID
  positionMs: number
}

const usePlaybackResume = create<{ resume: Resume | null }>()(
  persist((): { resume: Resume | null } => ({ resume: null }), { name: persistKey("playback-resume"), version: 1 })
)

const listeningSessions = createListeningSessionTracker()

const trackListeningSessions = () =>
  usePlayback.subscribe(({ book, positionMs, paused, loading }) => {
    if (book && !paused && !loading) listeningSessions.update(book.id, Math.round(positionMs), Date.now())
    else listeningSessions.pause()
  })

const bookPositionMs = () => Math.round(webAudioOutput.positionMs())

const writeResume = (book: PlayingBook) =>
  usePlaybackResume.setState({ resume: { libraryId: book.libraryId, bookId: book.id, positionMs: bookPositionMs() } })

const clearResume = () => usePlaybackResume.setState({ resume: null })

// Refetch only after the write lands: the server derives the play state from the stored position.
const syncProgress = async (book: PlayingBook, refresh: () => Promise<void>) => {
  const outcome = await webPlayStates
    .setPosition(book, bookPositionMs(), listeningSessions.current(book.id))
    .catch(() => undefined)
  if (outcome === "sent") await refresh()
  if (outcome === "kept") await host().library.refreshBook(book)
}

// While a book plays, only continue listening follows its position. The rest of the library catches up when the book
// starts or stops, which is also when its status changes.
const persistNow = () => {
  const { book } = usePlayback.getState()
  if (!book) return
  writeResume(book)
  void syncProgress(book, host().library.refreshContinueListening)
}

const timerWhile = <T>(
  select: (state: ReturnType<typeof usePlayback.getState>) => T,
  start: (value: T) => () => void
) => {
  let stop = start(select(usePlayback.getState()))
  const unsubscribe = usePlayback.subscribe((state, previous) => {
    if (select(state) === select(previous)) return
    stop()
    stop = start(select(state))
  })
  return () => {
    unsubscribe()
    stop()
  }
}

const persistWhilePlaying = () =>
  timerWhile(
    state => state.paused,
    paused => {
      if (paused) return () => {}
      const timer = setInterval(persistNow, PERSIST_INTERVAL)
      return () => clearInterval(timer)
    }
  )

const sleepCountdown = () =>
  timerWhile(
    state => state.sleep.endsAt,
    endsAt => {
      if (!endsAt) return () => {}
      const timer = setTimeout(
        () => {
          webAudioOutput.setPlaying(false)
          host().playback.cancelSleep()
        },
        Math.max(0, endsAt - Date.now())
      )
      return () => clearTimeout(timer)
    }
  )

// The position grows by a fraction of a second between updates while playing, more only for a seek. A seek past the
// end of the chapter is not the chapter running out, so the timer then waits for the end of the new one.
const NATURAL_STEP_MS = 5_000

const sleepAtChapterEnd = () =>
  usePlayback.subscribe((state, previous) => {
    const { book, sleep, paused, positionMs } = state
    if (!sleep.afterChapter || !book || book !== previous.book || paused) return
    const step = positionMs - previous.positionMs
    if (step <= 0 || step > NATURAL_STEP_MS) return
    if (locateChapter(book, positionMs).index === locateChapter(book, previous.positionMs).index) return
    webAudioOutput.setPlaying(false)
    host().playback.cancelSleep()
  })

const onEnded = () => {
  if (usePlayback.getState().sleep.afterChapter) host().playback.cancelSleep()
}

const onFailed = () => {
  const { book } = usePlayback.getState()
  if (!book) return
  const message = `Could not load the audio of ${book.title}`
  toast.error(message, { id: message })
}

const restore = async () => {
  const stored = usePlaybackResume.getState().resume
  if (!stored) return false
  const book = await host()
    .library.book({ libraryId: stored.libraryId, id: stored.bookId })
    .catch((error: unknown) => {
      if (isNotFoundError(error)) clearResume()
      return undefined
    })
  if (!book) return false
  if (await host().playback.play(book, { at: stored.positionMs, autoplay: false })) return true
  clearResume()
  return false
}

export const webBookKeeper: BookKeeper = {
  connect: () => {
    const disconnect = [
      trackListeningSessions(),
      persistWhilePlaying(),
      sleepCountdown(),
      sleepAtChapterEnd(),
      connectMediaSession(),
      webAudioOutput.on("pause", persistNow),
      webAudioOutput.on("seeked", persistNow),
      webAudioOutput.on("ended", onEnded),
      webAudioOutput.on("failed", onFailed),
    ]
    window.addEventListener("pagehide", persistNow)
    return () => {
      disconnect.forEach(off => off())
      window.removeEventListener("pagehide", persistNow)
    }
  },
  restore,
  // A freshly started book has no stored progress yet, so it is missing from continue listening until the server has
  // seen it once. Sync right away instead of waiting out the interval.
  started: book => {
    writeResume(book)
    void syncProgress(book, host().library.refreshPlayState)
  },
  stopped: (book, sync) => {
    if (book && sync) void syncProgress(book, host().library.refreshPlayState)
    clearResume()
  },
  sleep: () => {},
  reset: () => {
    usePlaybackResume.setState(usePlaybackResume.getInitialState(), true)
    void usePlaybackResume.persist.clearStorage()
  },
}
