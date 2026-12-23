import { webPlayStates } from "@dewey/downloads/play-states"
import { webBookFiles } from "@dewey/downloads/web-book-files"
import { htmlAudioOutput } from "@dewey/playback/html-audio-output"
import type { AppRuntime } from "./app-runtime"

export const webRuntime: AppRuntime = {
  start: () => Promise.resolve(),
  audio: htmlAudioOutput,
  bookFiles: webBookFiles,
  playStates: webPlayStates,
}
