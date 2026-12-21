import { Api, DeweyApiError } from "@dewey/client"
import { OFFLINE } from "@dewey/client/session"
import type { PlayStates } from "@dewey/runtime/app-runtime"
import { native } from "@dewey/runtime/native-plugins"
import { readyEntry, replaceEntry, updateRecord } from "./download-entries"

// The server cannot take a position while offline, so a downloaded book keeps it: the book shows and resumes from it,
// and the next fetch of the book sends it before reading the server's copy. The position is kept before it is sent,
// so one that fails later cannot overwrite a newer one.
export const webPlayStates: PlayStates = {
  setPosition: async (book, positionMs) => {
    const entry = readyEntry(book.id)
    if (!entry) {
      await Api.setBookProgress(book, { positionMs })
      return "sent"
    }
    replaceEntry({ ...entry, unsyncedPositionMs: positionMs })
    try {
      await webPlayStates.flush(book)
      return "sent"
    } catch {
      const kept = readyEntry(book.id)
      if (kept) updateRecord(kept, {})
      return "kept"
    }
  },

  flush: async ref => {
    const pending = readyEntry(ref.id)?.unsyncedPositionMs
    if (pending === undefined) return
    await Api.setBookProgress(ref, { positionMs: pending })
    // A newer position may have come in while this one was on its way.
    const entry = readyEntry(ref.id)
    if (entry?.unsyncedPositionMs === pending) updateRecord(entry, { unsyncedPositionMs: undefined })
  },
}

// The app's player keeps the position while no page runs, so there the native side does all of the above on the
// records, and the page only follows them.
export const nativePlayStates: PlayStates = {
  setPosition: async ({ libraryId, id }, positionMs) =>
    (await native.bookFiles.setPosition({ libraryId, bookId: id, positionMs })).outcome,

  flush: ({ libraryId, id }) =>
    native.bookFiles.flushPosition({ libraryId, bookId: id }).catch((error: unknown) => {
      throw (error as { code?: string }).code === "offline" ? new DeweyApiError(OFFLINE) : error
    }),
}

export const followNativePlayStates = () =>
  native.bookFiles.addListener("position", ({ bookId, unsyncedPositionMs }) => {
    const entry = readyEntry(bookId)
    if (entry) replaceEntry({ ...entry, unsyncedPositionMs: unsyncedPositionMs ?? undefined })
  })
