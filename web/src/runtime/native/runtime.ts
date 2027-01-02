import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { registerAppWorker } from "./app-worker"
import { COVER_CACHE } from "./app-worker-protocol"
import { connectNativeAudio, nativeAudioOutput } from "./audio-output"
import { connectBackButton } from "./back-button"
import { nativeBookFiles } from "./book-files"
import { nativeBookKeeper } from "./book-keeper"
import { nativeNavigation } from "./navigation"
import { followNativePlayStates, nativePlayStates } from "./play-states"
import { native } from "./plugins"
import { repaintOnReturn } from "./repaint-on-return"
import { checkServerVersion } from "./server-version"
import { nativeStorage } from "./storage"

export const nativeRuntime: AppRuntime = {
  start: async host => {
    setHost(host)
    repaintOnReturn()
    checkServerVersion()
    await Promise.all([
      registerAppWorker(),
      connectNativeAudio(),
      followNativePlayStates(),
      connectBackButton(nativeNavigation),
    ])
  },
  onRendered: () => void native.launchScreen.hide(),
  storage: nativeStorage,
  navigation: nativeNavigation,
  colorSystemBars: theme => void native.appearance.setTheme({ theme }),
  audio: nativeAudioOutput,
  keeper: nativeBookKeeper,
  bookFiles: nativeBookFiles,
  playStates: nativePlayStates,
  localNetwork: native.localNetwork,
  asksForServer: true,
  canDownloadOnWifiOnly: true,
  hasSleepTimerSettings: true,
  hasPagesOffline: () => true,
  clearCaches: async () => void (await caches.delete(COVER_CACHE)),
}
