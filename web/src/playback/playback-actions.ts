import { hashKey } from "@tanstack/react-query"
import { toast } from "sonner"
import { BookDetailed, UUID } from "@dewey/client"
import { queryClient } from "@dewey/client/query-client"
import { localUrl, trackSrc } from "@dewey/downloads"
import { isOnline } from "@dewey/hooks/online-status"
import { queries } from "@dewey/queries/query-definitions"
import { preferences } from "@dewey/state/preferences"
import { audio } from "./active-audio-output"
import { bookPositionMs, bookStarted, bookStopped, clearResume } from "./playback-progress"
import { usePlaybackResume } from "./playback-resume"
import { NO_SLEEP, PlayingBook, SleepTimer, usePlayback } from "./playback-store"
import { locateChapter, locateTrack } from "./sections"

export const RESTART_THRESHOLD = 5
export const SKIP_BACK = 15
export const SKIP_FORWARD = 30

export interface PlayOptions {
  // Book-level position; defaults to the stored progress when the book is in progress.
  at?: number
  autoplay?: boolean
}

const toPlayingBook = (book: BookDetailed): PlayingBook => ({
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
// refetched detail. The tracks stay because trackIndex and the loaded audio point into them.
export const followBookEdits = () =>
  queryClient.getQueryCache().subscribe(event => {
    const { book } = usePlayback.getState()
    if (!book || event.type !== "updated" || event.action.type !== "success") return
    if (event.query.queryHash !== hashKey(queries.books.detail(book.libraryId, book.id).queryKey)) return
    usePlayback.setState({ book: { ...toPlayingBook(event.query.state.data as BookDetailed), tracks: book.tracks } })
  })

const load = (book: PlayingBook, index: number, offsetMs: number, autoplay: boolean) => {
  const track = book.tracks[index]
  if (!isOnline() && !localUrl(track.id)) {
    const message = `${book.title} is not downloaded and unavailable offline`
    toast.error(message, { id: message })
    return
  }
  const previous = usePlayback.getState()
  const changed = previous.book?.id !== book.id
  if (changed) void bookStopped(previous)
  audio.load(trackSrc(track), offsetMs / 1000, autoplay)
  usePlayback.setState({ book, trackIndex: index, currentTime: offsetMs / 1000 })
  if (changed) void bookStarted()
}

// Picking the qplaying book again only resumes it: its cached position is behind the audio.
const play = async (
  target: BookDetailed | { libraryId: UUID; bookId: UUID },
  { at, autoplay = true }: PlayOptions = {}
): Promise<boolean> => {
  const id = "bookId" in target ? target.bookId : target.id
  if (usePlayback.getState().book?.id === id && at === undefined) {
    audio.setPlaying(autoplay)
    return true
  }

  const book =
    "bookId" in target
      ? await queryClient.query(queries.books.detail(target.libraryId, target.bookId)).catch(() => undefined)
      : target
  if (!book || book.tracks.length === 0) return false
  const resumeAt = book.status === "IN_PROGRESS" ? book.positionMs : 0
  const { index, offsetMs } = locateTrack(book.tracks, at ?? resumeAt)
  load(toPlayingBook(book), index, offsetMs, autoplay)
  return true
}

const jumpTo = (chapterIndex: number) => {
  const { book } = usePlayback.getState()
  const chapter = book?.chapters[chapterIndex]
  if (!book || !chapter) return
  const { index, offsetMs } = locateTrack(book.tracks, chapter.startMs)
  load(book, index, offsetMs, true)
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

const nextTrack = () => {
  const { book, trackIndex } = usePlayback.getState()
  if (book?.tracks[trackIndex + 1]) load(book, trackIndex + 1, 0, true)
}

const seekBook = (positionMs: number) => {
  const { book, trackIndex, paused } = usePlayback.getState()
  if (!book) return
  const { index, offsetMs } = locateTrack(book.tracks, positionMs)
  if (index === trackIndex) audio.seek(offsetMs / 1000)
  else load(book, index, offsetMs, !paused)
}

const skip = (seconds: number) => seekBook(bookPositionMs() + seconds * 1000)

// Without sync the stored position stays untouched. The server derives the finished flag from the
// position, so a write here would immediately undo a mark-as-played for the same book.
const stop = ({ sync = true }: { sync?: boolean } = {}) => {
  if (sync) void bookStopped(usePlayback.getState())
  usePlayback.setState({ book: null, trackIndex: 0 })
  audio.unload()
  clearResume()
}

const reset = () => {
  audio.unload()
  usePlayback.setState(usePlayback.getInitialState(), true)
  usePlaybackResume.setState(usePlaybackResume.getInitialState(), true)
  usePlaybackResume.persist.clearStorage()
}

const setSleep = (sleep: Partial<SleepTimer>) => usePlayback.setState({ sleep: { ...NO_SLEEP, ...sleep } })

export const playback = {
  play,
  toggle: () => audio.setPlaying(usePlayback.getState().paused),
  setPlaying: audio.setPlaying,
  jumpTo,
  next,
  previous,
  nextTrack,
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
