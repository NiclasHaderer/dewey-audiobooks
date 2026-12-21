import { QueryKey } from "@tanstack/react-query"
import { DeweyApiError, UUID } from "@dewey/client"
import { persistedStore } from "@dewey/client/app-storage"
import { invalidate, queryClient } from "@dewey/client/query-client"
import { bookDownloads } from "@dewey/downloads"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import { runtime } from "@dewey/runtime"
import type { BookKeeper } from "./book-keeper"
import { connectMediaSession } from "./media-session"
import { bookPositionMs, playback } from "./playback-actions"
import { PlayingBook, usePlayback } from "./playback-store"
import { locateChapter } from "./sections"

const PERSIST_INTERVAL = 15_000

interface Resume {
  libraryId: UUID
  bookId: UUID
  positionMs: number
}

const usePlaybackResume = persistedStore("playback-resume", (): { resume: Resume | null } => ({ resume: null }), {
  version: 1,
})

const writeResume = (book: PlayingBook) =>
  usePlaybackResume.setState({ resume: { libraryId: book.libraryId, bookId: book.id, positionMs: bookPositionMs() } })

const clearResume = () => usePlaybackResume.setState({ resume: null })

// Refetch only after the write lands: the server derives the play state from the stored position.
const syncProgress = async (book: PlayingBook, stale: readonly QueryKey[]) => {
  const outcome = await bookDownloads.setPosition(book, bookPositionMs()).catch(() => undefined)
  if (outcome === "sent") await invalidate(stale)
  if (outcome === "kept") await invalidate([queries.books.detail(book.libraryId, book.id).queryKey])
}

// While a book plays, only continue listening follows its position. The rest of the library catches up when the book
// starts or stops, which is also when its status changes.
const persistNow = () => {
  const { book } = usePlayback.getState()
  if (!book) return
  writeResume(book)
  void syncProgress(book, invalidates.continueListening)
}

// Runs a timer for as long as the store's value asks for one, restarting it when the value changes.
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
          playback.setPlaying(false)
          playback.cancelSleep()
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
    playback.setPlaying(false)
    playback.cancelSleep()
  })

// The end of the book is the end of its last chapter.
const onEnded = () => {
  if (usePlayback.getState().sleep.afterChapter) playback.cancelSleep()
}

const restore = async () => {
  const stored = usePlaybackResume.getState().resume
  if (!stored) return false
  const book = await queryClient
    .query(queries.books.detail(stored.libraryId, stored.bookId))
    .catch((error: unknown) => {
      if (error instanceof DeweyApiError && error.status === 404) clearResume()
      return undefined
    })
  if (!book) return false
  if (await playback.play(book, { at: stored.positionMs, autoplay: false })) return true
  clearResume()
  return false
}

// The page keeps everything around the book itself, so it all stops with the page.
export const pageKeeper: BookKeeper = {
  connect: () => {
    const disconnect = [
      persistWhilePlaying(),
      sleepCountdown(),
      sleepAtChapterEnd(),
      connectMediaSession(),
      runtime.audio.on("pause", persistNow),
      runtime.audio.on("seeked", persistNow),
      runtime.audio.on("ended", onEnded),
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
    void syncProgress(book, invalidates.playState)
  },
  stopped: (book, sync) => {
    if (book && sync) void syncProgress(book, invalidates.playState)
    clearResume()
  },
  sleep: () => {},
  reset: () => {
    usePlaybackResume.setState(usePlaybackResume.getInitialState(), true)
    void usePlaybackResume.persist.clearStorage()
  },
}
