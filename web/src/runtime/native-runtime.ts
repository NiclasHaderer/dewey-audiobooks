import { nativeBookFiles } from "@dewey/downloads/native-book-files"
import { followNativePlayStates, nativePlayStates } from "@dewey/downloads/play-states"
import { connectNativeAudio, nativeAudioOutput } from "@dewey/playback/native-audio-output"
import type { AppRuntime } from "./app-runtime"
import { native } from "./native-plugins"

// The page reads its stores synchronously, so the app loads what the native side keeps once, at start, and passes on
// every write.
const values = new Map<string, string>()
const externalChanges = new Set<(key: string) => void>()

// The book plays on, downloads and keeps its progress while no page runs, so the native side does all of that, and the
// page only passes its calls on and shows what the native side reports.
export const nativeRuntime: AppRuntime = {
  start: async () => {
    const { entries } = await native.appStore.load()
    for (const [key, value] of Object.entries(entries)) values.set(key, value)
    await Promise.all([
      native.appStore.addListener("change", ({ key, value }) => {
        if (value === null) values.delete(key)
        else values.set(key, value)
        externalChanges.forEach(listener => listener(key))
      }),
      connectNativeAudio(),
      followNativePlayStates(),
    ])
  },
  storage: {
    getItem: key => values.get(key) ?? null,
    setItem: (key, value) => {
      values.set(key, value)
      void native.appStore.set({ key, value })
    },
    removeItem: key => {
      values.delete(key)
      void native.appStore.set({ key, value: null })
    },
    onExternalChange: listener => void externalChanges.add(listener),
  },
  audio: nativeAudioOutput,
  bookFiles: nativeBookFiles,
  playStates: nativePlayStates,
  // The native side stores the renewed token, which comes back to the page as a change of its session store.
  renewSession: async () => {
    const renewed = await native.session.renew()
    return "accessToken" in renewed ? renewed : renewed.failed
  },
}
