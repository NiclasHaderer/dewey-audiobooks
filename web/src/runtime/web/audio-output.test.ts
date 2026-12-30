import { beforeEach, expect, test, vi } from "vitest"
import type { PlayingBook } from "@dewey/playback/playback-store"
import type { AudioOutput } from "../audio-output"
import type { Host } from "../host"

// Like a browser, which stays unpaused when the audio fails to load and only tries again once the source is set anew.
class FakeAudio extends EventTarget {
  paused = true
  ended = false
  seeking = false
  readyState = 0
  currentTime = 0
  volume = 1
  playbackRate = 1
  error: { code: number } | null = null
  loads: string[] = []

  getAttribute = () => this.loads.at(-1) ?? null

  set src(src: string) {
    this.loads.push(src)
    this.error = null
  }

  play = () => {
    if (this.error) return Promise.reject(new DOMException("No supported source", "NotSupportedError"))
    this.paused = false
    return Promise.resolve()
  }

  pause = () => {
    this.paused = true
    this.dispatchEvent(new Event("pause"))
  }

  fail = () => {
    this.error = { code: 4 }
    this.dispatchEvent(new Event("error"))
  }
}

const book = { tracks: [{ id: "track", durationMs: 60_000 }] } as unknown as PlayingBook
const failed = vi.fn()

let audio: FakeAudio
let output: AudioOutput

beforeEach(async () => {
  failed.mockReset()
  audio = new FakeAudio()
  vi.stubGlobal("document", { createElement: () => audio })
  vi.stubGlobal("HTMLMediaElement", { HAVE_FUTURE_DATA: 3 })
  vi.resetModules()
  const { setHost } = await import("../host")
  setHost({ server: { url: (path: string) => path } } as unknown as Host)
  output = (await import("./audio-output")).webAudioOutput
  output.on("failed", failed)
})

test("audio that fails to load stops playing instead of loading forever", () => {
  output.load(book, 30_000, true)
  expect(output.snapshot()).toMatchObject({ paused: false, loading: true })

  audio.fail()

  expect(output.snapshot()).toMatchObject({ paused: true, loading: false, positionMs: 30_000 })
  expect(failed).toHaveBeenCalledOnce()
})

test("playing after a failure loads the audio again from the same position", () => {
  output.load(book, 30_000, true)
  audio.fail()

  output.setPlaying(true)

  expect(audio.loads).toEqual(["/api/stream/audio/track", "/api/stream/audio/track"])
  expect(output.snapshot()).toMatchObject({ paused: false, positionMs: 30_000 })
})

test("a failure while paused is only reported once the user plays", () => {
  output.load(book, 0, false)
  audio.fail()
  expect(failed).not.toHaveBeenCalled()

  output.setPlaying(true)
  audio.fail()

  expect(failed).toHaveBeenCalledOnce()
})
