import { DeweyApiError } from "@dewey/client/api-error"
import { readyEntry, replaceEntry } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { host } from "../host"
import { native } from "./plugins"

export const nativePlayStates: PlayStates = {
  setPosition: async ({ libraryId, id }, positionMs) =>
    (await native.bookFiles.setPosition({ libraryId, bookId: id, positionMs })).outcome,

  flush: ({ id }) =>
    native.bookFiles.flushPosition({ bookId: id }).catch((error: unknown) => {
      const offline = (error as { code?: string }).code === "offline"
      throw offline ? new DeweyApiError({ success: false, error: "You are offline" }) : error
    }),

  flushAll: async () => {
    const { sent } = await native.bookFiles.flushPositions()
    if (sent) await host().library.refreshPlayState()
  },
}

export const followNativePlayStates = () =>
  native.bookFiles.addListener("position", ({ bookId, unsynced }) => {
    const entry = readyEntry(bookId)
    if (entry) replaceEntry({ ...entry, unsynced: unsynced ?? undefined })
  })
