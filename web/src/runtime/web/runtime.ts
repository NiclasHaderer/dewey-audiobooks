import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { registerAppUpdates } from "./app-update"
import { webAudioOutput } from "./audio-output"
import { webBookFiles } from "./book-files"
import { webBookKeeper } from "./book-keeper"
import { webNavigation } from "./navigation"
import { webPlayStates } from "./play-states"
import { unsentPositions } from "./unsent-positions"

const granted = () => Promise.resolve({ granted: true })

export const webRuntime: AppRuntime = {
  start: host => {
    setHost(host)
    registerAppUpdates()
    return unsentPositions.load()
  },
  onRendered: () => {},
  storage: localStorage,
  navigation: webNavigation,
  colorSystemBars: () =>
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute("content", getComputedStyle(document.body).backgroundColor),
  audio: webAudioOutput,
  keeper: webBookKeeper,
  bookFiles: webBookFiles,
  playStates: webPlayStates,
  localNetwork: { isGranted: granted, request: granted },
  asksForServer: false,
  canDownloadOnWifiOnly: false,
  canSleepAutomatically: false,
  // The service worker precaches every page.
  hasPagesOffline: () => navigator.serviceWorker?.controller != null,
  clearCaches: () => Promise.resolve(),
}
