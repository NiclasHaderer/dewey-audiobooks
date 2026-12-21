import { invalidate, queryClient } from "@dewey/client/query-client"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import type { BookKeeper } from "./book-keeper"
import { nativeAudioOutput, playingNatively, sleepNatively } from "./native-audio-output"
import { toPlayingBook } from "./playback-actions"
import { usePlayback } from "./playback-store"

// The player keeps the book's progress, resume point, sleep timer and notification itself, so the page only follows
// what it reports.
export const appKeeper: BookKeeper = {
  connect: () => {
    const disconnect = [
      // While a book plays, only continue listening follows its position, as in the browser.
      nativeAudioOutput.on("synced", () => void invalidate(invalidates.continueListening)),
      nativeAudioOutput.on("kept", () => {
        const { book } = usePlayback.getState()
        if (book) void invalidate([queries.books.detail(book.libraryId, book.id).queryKey])
      }),
      nativeAudioOutput.on("stopped", () => {
        usePlayback.setState({ book: null, positionMs: 0 })
        void invalidate(invalidates.playState)
      }),
    ]
    return () => disconnect.forEach(off => off())
  },
  // The book the player had loaded before the page started: playing, paused, or brought back paused from its own
  // resume point.
  restore: async () => {
    const playing = await playingNatively()
    if (!playing) return false
    const book = await queryClient.query(queries.books.detail(playing.libraryId, playing.bookId)).catch(() => undefined)
    if (!book) return false
    usePlayback.setState({ book: toPlayingBook(book), ...nativeAudioOutput.snapshot() })
    return true
  },
  started: () => {},
  stopped: () => {},
  sleep: sleepNatively,
  reset: () => {},
}
