import { nativeBookFiles } from "@dewey/downloads/native-book-files"
import { followNativePlayStates, nativePlayStates } from "@dewey/downloads/play-states"
import { connectNativeAudio, nativeAudioOutput } from "@dewey/playback/native-audio-output"
import type { AppRuntime } from "./app-runtime"

export const nativeRuntime: AppRuntime = {
  start: async () => {
    await Promise.all([connectNativeAudio(), followNativePlayStates()])
  },
  audio: nativeAudioOutput,
  bookFiles: nativeBookFiles,
  playStates: nativePlayStates,
}
