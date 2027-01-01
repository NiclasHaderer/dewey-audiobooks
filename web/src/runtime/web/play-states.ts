import type { ListeningSession } from "@dewey/client"
import { readyEntry, replaceEntry, saveEntry, updateRecord } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { host } from "../host"
import { webBookFiles } from "./book-files"

const withKept = (kept: ListeningSession[], sessions: ListeningSession[]) => [
  ...kept.filter(({ id }) => sessions.every(session => session.id !== id)),
  ...sessions,
]

// The server cannot take a position while offline, so a downloaded book keeps it, along with what was listened to: the
// book shows and resumes from it, and the next fetch of the book sends it before reading the server's copy. The position
// is kept before it is sent, so one that fails later cannot overwrite a newer one.
export const webPlayStates: PlayStates = {
  setPosition: async (book, positionMs, sessions = []) => {
    const at = new Date().toISOString()
    const entry = readyEntry(book.id)
    if (!entry) {
      await host().server.setBookProgress(book, { positionMs, at, sessions })
      return "sent"
    }
    const kept = entry.unsynced?.sessions ?? []
    replaceEntry({ ...entry, unsynced: { positionMs, at, sessions: withKept(kept, sessions) } })
    try {
      await webPlayStates.flush(book)
      return "sent"
    } catch {
      const kept = readyEntry(book.id)
      if (kept) saveEntry(webBookFiles, kept)
      return "kept"
    }
  },

  flush: async ref => {
    const pending = readyEntry(ref.id)?.unsynced
    if (!pending) return
    await host().server.setBookProgress(ref, pending)
    // A newer position may have come in while this one was on its way.
    const entry = readyEntry(ref.id)
    if (entry?.unsynced === pending) updateRecord(webBookFiles, entry, { unsynced: undefined })
  },

  // Only downloaded books keep a position here, and each fetch of those sends it.
  flushAll: () => Promise.resolve(),
}
