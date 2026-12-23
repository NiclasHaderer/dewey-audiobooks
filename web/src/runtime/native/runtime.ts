import type { AppRuntime } from "../app-runtime"
import { setHost } from "../host"
import { registerAppWorker } from "./app-worker"
import { COVER_CACHE } from "./app-worker-protocol"
import { connectNativeAudio, nativeAudioOutput } from "./audio-output"
import { nativeBookFiles } from "./book-files"
import { nativeBookKeeper } from "./book-keeper"
import { followNativePlayStates, nativePlayStates } from "./play-states"
import { native } from "./plugins"
import { nativeStorage } from "./storage"

export const nativeRuntime: AppRuntime = {
  start: async host => {
    setHost(host)
    registerAppWorker()
    await Promise.all([connectNativeAudio(), followNativePlayStates()])
  },
  storage: nativeStorage,
  audio: nativeAudioOutput,
  keeper: nativeBookKeeper,
  bookFiles: nativeBookFiles,
  playStates: nativePlayStates,
  localNetwork: native.localNetwork,
  asksForServer: true,
  hasPagesOffline: () => true,
  clearCaches: async () => void (await caches.delete(COVER_CACHE)),
}
