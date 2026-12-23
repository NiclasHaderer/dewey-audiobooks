import { readyEntry, replaceEntry, updateRecord } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { host } from "../host"
import { webBookFiles } from "./web-book-files"

// The server cannot take a position while offline, so a downloaded book keeps it: the book shows and resumes from it,
// and the next fetch of the book sends it before reading the server's copy. The position is kept before it is sent,
// so one that fails later cannot overwrite a newer one.
export const webPlayStates: PlayStates = {
  setPosition: async (book, positionMs) => {
    const entry = readyEntry(book.id)
    if (!entry) {
      await host().server.setBookProgress(book, { positionMs })
      return "sent"
    }
    replaceEntry({ ...entry, unsyncedPositionMs: positionMs })
    try {
      await webPlayStates.flush(book)
      return "sent"
    } catch {
      const kept = readyEntry(book.id)
      if (kept) updateRecord(webBookFiles, kept, {})
      return "kept"
    }
  },

  flush: async ref => {
    const pending = readyEntry(ref.id)?.unsyncedPositionMs
    if (pending === undefined) return
    await host().server.setBookProgress(ref, { positionMs: pending })
    // A newer position may have come in while this one was on its way.
    const entry = readyEntry(ref.id)
    if (entry?.unsyncedPositionMs === pending) updateRecord(webBookFiles, entry, { unsyncedPositionMs: undefined })
  },
}
