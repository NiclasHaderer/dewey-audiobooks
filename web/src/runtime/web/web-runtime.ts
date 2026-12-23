import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { registerAppUpdates } from "./app-update"
import { htmlAudioOutput } from "./html-audio-output"
import { pageKeeper } from "./page-keeper"
import { webBookFiles } from "./web-book-files"
import { webPlayStates } from "./web-play-states"

const granted = () => Promise.resolve({ granted: true })

export const webRuntime: AppRuntime = {
  start: host => {
    setHost(host)
    registerAppUpdates()
    return Promise.resolve()
  },
  storage: localStorage,
  audio: htmlAudioOutput,
  keeper: pageKeeper,
  bookFiles: webBookFiles,
  playStates: webPlayStates,
  localNetwork: { isGranted: granted, request: granted },
  asksForServer: false,
  // The service worker precaches every page.
  hasPagesOffline: () => navigator.serviceWorker?.controller != null,
  clearCaches: () => Promise.resolve(),
}
