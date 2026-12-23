import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { appKeeper } from "./app-keeper"
import { registerAppWorker } from "./app-worker"
import { COVER_CACHE } from "./app-worker-protocol"
import { connectNativeAudio, nativeAudioOutput } from "./native-audio-output"
import { nativeBookFiles } from "./native-book-files"
import { followNativePlayStates, nativePlayStates } from "./native-play-states"
import { native } from "./native-plugins"
import { nativeStorage } from "./native-storage"

export const nativeRuntime: AppRuntime = {
  start: async host => {
    setHost(host)
    registerAppWorker()
    await Promise.all([connectNativeAudio(), followNativePlayStates()])
  },
  storage: nativeStorage,
  audio: nativeAudioOutput,
  keeper: appKeeper,
  bookFiles: nativeBookFiles,
  playStates: nativePlayStates,
  localNetwork: native.localNetwork,
  asksForServer: true,
  hasPagesOffline: () => true,
  clearCaches: async () => void (await caches.delete(COVER_CACHE)),
}
