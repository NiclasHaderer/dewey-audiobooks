import { QueryKey } from "@tanstack/react-query"
import { Api } from "@dewey/client"
import { invalidate } from "@dewey/client/query-client"
import { bookDownloads } from "@dewey/downloads"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import { audio } from "./active-audio-output"
import { usePlaybackResume } from "./playback-resume"
import { PlaybackState, PlayingBook, usePlayback } from "./playback-store"
import { trackStartMs } from "./track-position"

type Playing = Pick<PlaybackState, "book" | "trackIndex">

export const bookPositionMs = (state: Playing = usePlayback.getState()): number =>
  state.book ? Math.round(trackStartMs(state.book.tracks, state.trackIndex) + audio.currentTime() * 1000) : 0

// Refetch only after the write lands: the server derives the play state from the stored position.
const syncProgress = async (book: PlayingBook, positionMs: number, stale: readonly QueryKey[]) => {
  try {
    await Api.setBookProgress({ libraryId: book.libraryId, id: book.id }, { positionMs })
  } catch {
    if (bookDownloads.keepPosition(book.id, positionMs)) {
      await invalidate([queries.books.detail(book.libraryId, book.id).queryKey])
    }
    return
  }
  bookDownloads.positionSynced(book.id)
  await invalidate(stale)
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
