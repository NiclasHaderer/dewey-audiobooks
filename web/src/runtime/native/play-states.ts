import { DeweyApiError } from "@dewey/client/api-error"
import { showUnsynced } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { host } from "../host"
import { native } from "./plugins"

export const nativePlayStates: PlayStates = {
  setPosition: async ({ libraryId, id }, positionMs) =>
    (await native.playStates.setPosition({ libraryId, bookId: id, positionMs })).outcome,

  flush: ({ id }) =>
    native.playStates.flush({ bookId: id }).catch((error: unknown) => {
      const offline = (error as { code?: string }).code === "offline"
      throw offline ? new DeweyApiError({ success: false, error: "You are offline" }) : error
    }),

  flushAll: async () => {
    const { sent } = await native.playStates.flushAll()
    if (sent) await host().library.refreshPlayState()
  },
}

export const followNativePlayStates = () =>
  native.playStates.addListener("change", ({ bookId, unsynced }) => showUnsynced(bookId, unsynced ?? undefined))
