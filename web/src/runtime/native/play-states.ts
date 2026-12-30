import { DeweyApiError } from "@dewey/client/api-error"
import { readyEntry, replaceEntry } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { native } from "./plugins"

export const nativePlayStates: PlayStates = {
  setPosition: async ({ libraryId, id }, positionMs) =>
    (await native.bookFiles.setPosition({ libraryId, bookId: id, positionMs })).outcome,

  flush: ({ libraryId, id }) =>
    native.bookFiles.flushPosition({ libraryId, bookId: id }).catch((error: unknown) => {
      const offline = (error as { code?: string }).code === "offline"
      throw offline ? new DeweyApiError({ success: false, error: "You are offline" }) : error
    }),
}

export const followNativePlayStates = () =>
  native.bookFiles.addListener("position", ({ bookId, unsyncedPositionMs }) => {
    const entry = readyEntry(bookId)
    if (entry)
      replaceEntry({ ...entry, unsynced: unsyncedPositionMs === null ? undefined : { positionMs: unsyncedPositionMs } })
  })
