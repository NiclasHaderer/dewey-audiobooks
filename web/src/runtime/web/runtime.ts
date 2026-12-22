import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { registerAppUpdates } from "./app-update"
import { webAudioOutput } from "./audio-output"
import { webBookFiles } from "./book-files"
import { webBookKeeper } from "./book-keeper"
import { webPlayStates } from "./play-states"

const granted = () => Promise.resolve({ granted: true })

export const webRuntime: AppRuntime = {
  start: host => {
    setHost(host)
    registerAppUpdates()
    return Promise.resolve()
  },
  onRendered: () => {},
  storage: localStorage,
  audio: webAudioOutput,
  keeper: webBookKeeper,
  bookFiles: webBookFiles,
  playStates: webPlayStates,
  localNetwork: { isGranted: granted, request: granted },
  asksForServer: false,
  canDownloadOnWifiOnly: false,
  // The service worker precaches every page.
  hasPagesOffline: () => navigator.serviceWorker?.controller != null,
  clearCaches: () => Promise.resolve(),
}
