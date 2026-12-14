import { QueryKey } from "@tanstack/react-query"
import { invalidate } from "@dewey/client/query-client"
import { bookDownloads } from "@dewey/downloads"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import { audio } from "./active-audio-output"
import { usePlaybackResume } from "./playback-resume"
import { PlaybackState, PlayingBook, playingPositionMs, usePlayback } from "./playback-store"

type Playing = Pick<PlaybackState, "book" | "trackIndex">

// Reads the audio itself, which is ahead of the store's copy between two position updates.
export const bookPositionMs = (state: Playing = usePlayback.getState()): number =>
  Math.round(playingPositionMs({ ...state, currentTime: audio.currentTime() }))

// Refetch only after the write lands: the server derives the play state from the stored position.
const syncProgress = async (book: PlayingBook, positionMs: number, stale: readonly QueryKey[]) => {
  const outcome = await bookDownloads.changePlayState(book, { positionMs }).catch(() => undefined)
  if (outcome === "sent") await invalidate(stale)
  if (outcome === "kept") await invalidate([queries.books.detail(book.libraryId, book.id).queryKey])
}

// While a book plays, only continue listening follows its position. The rest of the library catches up when the book
// starts or stops, which is also when its status changes.
export const syncCurrentProgress = (): Promise<void> => {
  const { book } = usePlayback.getState()
  return book ? syncProgress(book, bookPositionMs(), invalidates.continueListening) : Promise.resolve()
}

export const writeResume = () => {
  const { book } = usePlayback.getState()
  if (!book) return
  usePlaybackResume.setState({ resume: { libraryId: book.libraryId, bookId: book.id, positionMs: bookPositionMs() } })
}

export const clearResume = () => usePlaybackResume.setState({ resume: null })

// Called before the audio moves on, while the position still belongs to the stopped book.
export const bookStopped = (stopped: Playing): Promise<void> =>
  stopped.book ? syncProgress(stopped.book, bookPositionMs(stopped), invalidates.playState) : Promise.resolve()

// A freshly started book has no stored progress yet, so it is missing from continue listening
// until the server has seen it once. Sync right away instead of waiting out the interval.
export const bookStarted = (): Promise<void> => {
  writeResume()
  return bookStopped(usePlayback.getState())
}
