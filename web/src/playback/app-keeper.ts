import { invalidate, queryClient } from "@dewey/client/query-client"
import { invalidates, queries } from "@dewey/queries/query-definitions"
import type { BookKeeper } from "./book-keeper"
import { nativeAudioOutput, playingNatively, sleepNatively } from "./native-audio-output"
import { usePlayback } from "./playback-store"

export const appKeeper: BookKeeper = {
  connect: () => {
    const disconnect = [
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
  restore: async () => {
    const book = await playingNatively()
    if (!book) return false
    usePlayback.setState({ book, ...nativeAudioOutput.snapshot() })
    // The player's copy may be outdated. followBookEdits picks up the server's answer.
    queryClient.query({ ...queries.books.detail(book.libraryId, book.id), staleTime: 0 }).catch(() => undefined)
    return true
  },
  started: () => {},
  stopped: () => {},
  sleep: sleepNatively,
  reset: () => {},
}
