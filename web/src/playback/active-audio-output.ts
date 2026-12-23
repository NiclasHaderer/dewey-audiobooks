import { isNativeApp } from "@dewey/client/server"
import { AudioOutput } from "./audio-output"
import { htmlAudioOutput } from "./html-audio-output"
import { nativeAudioOutput } from "./native-audio-output"

export const audio: AudioOutput = isNativeApp ? nativeAudioOutput : htmlAudioOutput
