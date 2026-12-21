import { hashKey } from "@tanstack/react-query"
import { toast } from "sonner"
import { BookDetailed, UUID } from "@dewey/client"
import { queryClient } from "@dewey/client/query-client"
import { localUrl, trackSrc } from "@dewey/downloads"
import { isOnline } from "@dewey/hooks/online-status"
import { queries } from "@dewey/queries/query-definitions"
import { runtime } from "@dewey/runtime"
import { preferences } from "@dewey/state/preferences"
import type { LoadedBook } from "./audio-output"
import { keeper } from "./book-keeper"
import { RESTART_THRESHOLD, SKIP_BACK, SKIP_FORWARD } from "./playback-constants"
import { NO_SLEEP, PlayingBook, SleepTimer, usePlayback } from "./playback-store"
import { locateChapter, locateTrack } from "./sections"

export { RESTART_THRESHOLD, SKIP_BACK, SKIP_FORWARD }

export interface PlayOptions {
  // Book-level position; defaults to the stored progress when the book is in progress.
  at?: number
  autoplay?: boolean
}

export const toPlayingBook = (book: BookDetailed): PlayingBook => ({
  libraryId: book.libraryId,
  id: book.id,
  title: book.title,
  durationMs: book.durationMs,
  authors: book.authors,
  coverID: book.coverID,
  tracks: book.tracks,
  chapters: book.chapters,
})

// The player holds a copy of the book it started, so an edit, like new chapters, only reaches it through the
// refetched detail. The tracks stay because the loaded audio points into them.
export const followBookEdits = () =>
  queryClient.getQueryCache().subscribe(event => {
    const { book } = usePlayback.getState()
    if (!book || event.type !== "updated" || event.action.type !== "success") return
    if (event.query.queryHash !== hashKey(queries.books.detail(book.libraryId, book.id).queryKey)) return
    usePlayback.setState({ book: { ...toPlayingBook(event.query.state.data as BookDetailed), tracks: book.tracks } })
  })

const load = (book: PlayingBook, positionMs: number, autoplay: boolean) => {
  const track = book.tracks[locateTrack(book.tracks, positionMs).index]
  if (!isOnline() && !localUrl(track.id)) {
    const message = `${book.title} is not downloaded and unavailable offline`
    toast.error(message, { id: message })
    return
  }
  const previous = usePlayback.getState().book
  const changed = previous?.id !== book.id
  if (changed) keeper.stopped(previous, true)
  runtime.audio.load(loadedBook(book), positionMs, autoplay)
  usePlayback.setState({ book, positionMs })
  if (changed) keeper.started(book)
}

const loadedBook = (book: PlayingBook): LoadedBook => ({ book, srcs: book.tracks.map(trackSrc) })

// Reads the audio itself, which is ahead of the store's copy between two position updates.
export const bookPositionMs = (): number => Math.round(runtime.audio.positionMs())

// Picking the playing book again only resumes it, because its cached position is behind the audio.
const play = async (
  target: BookDetailed | { libraryId: UUID; bookId: UUID },
  { at, autoplay = true }: PlayOptions = {}
): Promise<boolean> => {
  const id = "bookId" in target ? target.bookId : target.id
  if (usePlayback.getState().book?.id === id && at === undefined) {
    runtime.audio.setPlaying(autoplay)
    return true
  }

  const book =
    "bookId" in target
      ? await queryClient.query(queries.books.detail(target.libraryId, target.bookId)).catch(() => undefined)
      : target
  if (!book || book.tracks.length === 0) return false
  const resumeAt = book.status === "IN_PROGRESS" ? book.positionMs : 0
  load(toPlayingBook(book), at ?? resumeAt, autoplay)
  return true
}

const jumpTo = (chapterIndex: number) => {
  const { book } = usePlayback.getState()
  const chapter = book?.chapters[chapterIndex]
  if (!book || !chapter) return
  seekBook(chapter.startMs)
  runtime.audio.setPlaying(true)
}

const next = () => {
  const { book } = usePlayback.getState()
  if (book) jumpTo(locateChapter(book, bookPositionMs()).index + 1)
}

// Previous restarts the chapter, or goes back one when the current one has barely started.
export const previousChapter = (book: PlayingBook, positionMs: number) => {
  const { index, chapter } = locateChapter(book, positionMs)
  if (positionMs - chapter.startMs > RESTART_THRESHOLD * 1000) return { restartAt: chapter.startMs }
  return index > 0 ? { index: index - 1 } : undefined
}

const previous = () => {
  const { book } = usePlayback.getState()
  const target = book && previousChapter(book, bookPositionMs())
  if (!target) return
  if (target.restartAt !== undefined) seekBook(target.restartAt)
  else jumpTo(target.index)
}

const seekBook = (positionMs: number) => {
  if (!usePlayback.getState().book) return
  runtime.audio.seek(positionMs)
  usePlayback.setState({ positionMs })
}

const skip = (seconds: number) => seekBook(bookPositionMs() + seconds * 1000)

// Without sync the stored position stays untouched. The server derives the finished flag from the
// position, so a write here would immediately undo a mark-as-played for the same book.
const stop = ({ sync = true }: { sync?: boolean } = {}) => {
  keeper.stopped(usePlayback.getState().book, sync)
  usePlayback.setState({ book: null, positionMs: 0 })
  runtime.audio.unload(sync)
}

const reset = () => {
  runtime.audio.unload(false)
  usePlayback.setState(usePlayback.getInitialState(), true)
  keeper.reset()
}

const setSleep = (sleep: Partial<SleepTimer>) => {
  const timer = { ...NO_SLEEP, ...sleep }
  usePlayback.setState({ sleep: timer })
  keeper.sleep(timer)
}

export const playback = {
  play,
  toggle: () => runtime.audio.setPlaying(usePlayback.getState().paused),
  setPlaying: (playing: boolean) => runtime.audio.setPlaying(playing),
  jumpTo,
  next,
  previous,
  skip,
  seekBook,
  setSpeed: preferences.setPlaybackSpeed,
  setVolume: preferences.setVolume,
  sleepIn: (minutes: number) => setSleep({ minutes, endsAt: Date.now() + minutes * 60_000 }),
  sleepAfterChapter: () => setSleep({ afterChapter: true }),
  cancelSleep: () => setSleep({}),
  stop,
  reset,
}
