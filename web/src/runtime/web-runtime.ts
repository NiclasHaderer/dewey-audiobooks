import { isNetworkError } from "@dewey/client/api-error"
import { PublicApi } from "@dewey/client/public-api"
import { webPlayStates } from "@dewey/downloads/play-states"
import { webBookFiles } from "@dewey/downloads/web-book-files"
import { htmlAudioOutput } from "@dewey/playback/html-audio-output"
import type { AppRuntime } from "./app-runtime"

// The page runs everything itself, and only while it is open.
export const webRuntime: AppRuntime = {
  start: () => Promise.resolve(),
  storage: {
    getItem: key => localStorage.getItem(key),
    setItem: (key, value) => localStorage.setItem(key, value),
    removeItem: key => localStorage.removeItem(key),
    onExternalChange: () => {},
  },
  audio: htmlAudioOutput,
  bookFiles: webBookFiles,
  playStates: webPlayStates,
  renewSession: () =>
    PublicApi.refreshAccessToken().then(
      ({ accessToken }) => ({ accessToken }),
      (error: unknown) => (isNetworkError(error) ? "offline" : "failed")
    ),
}
