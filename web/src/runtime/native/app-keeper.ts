import { usePlayback } from "@dewey/playback/playback-store"
import type { BookKeeper } from "../book-keeper"
import { host } from "../host"
import { nativeAudioOutput, playingNatively, sleepNatively } from "./native-audio-output"

export const appKeeper: BookKeeper = {
  connect: () => {
    const disconnect = [
      nativeAudioOutput.on("synced", () => void host().library.refreshContinueListening()),
      nativeAudioOutput.on("kept", () => {
        const { book } = usePlayback.getState()
        if (book) void host().library.refreshBook(book)
      }),
      nativeAudioOutput.on("stopped", () => {
        usePlayback.setState({ book: null, positionMs: 0 })
        void host().library.refreshPlayState()
      }),
    ]
    return () => disconnect.forEach(off => off())
  },
  restore: async () => {
    const book = await playingNatively()
    if (!book) return false
    usePlayback.setState({ book, ...nativeAudioOutput.snapshot() })
    // The player's copy may be outdated. followBookEdits picks up the server's answer.
    host()
      .library.book(book, { fresh: true })
      .catch(() => undefined)
    return true
  },
  started: () => {},
  stopped: () => {},
  sleep: sleepNatively,
  reset: () => {},
}
