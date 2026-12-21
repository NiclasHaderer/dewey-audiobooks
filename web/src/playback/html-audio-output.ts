import type { Track } from "@dewey/client"
import type { AudioOutput, PlaybackEvent, PlaybackSnapshot } from "./audio-output"
import { locateTrack, trackStartMs } from "./sections"

const EVENTS = [
  "timeupdate",
  "durationchange",
  "loadedmetadata",
  "play",
  "pause",
  "waiting",
  "playing",
  "seeking",
  "seeked",
  "ended",
  "emptied",
  "ratechange",
  "volumechange",
]

const BOOK_ENDED = "bookended"

let element: HTMLAudioElement | undefined

let srcs: string[] = []
let tracks: Track[] = []
let trackIndex = 0

const clamp01 = (value: number) => Math.min(1, Math.max(0, value))

// The end of a file moves on to the next one, so only the last one ends the book. This listener comes before any
// other, so they all see the position already in the next file.
const media = (): HTMLAudioElement => {
  if (element) return element
  const created = document.createElement("audio")
  created.addEventListener("ended", () => {
    if (trackIndex < srcs.length - 1) show(trackStartMs(tracks, trackIndex + 1), true)
    else created.dispatchEvent(new Event(BOOK_ENDED))
  })
  return (element = created)
}

const play = () =>
  void media()
    .play()
    .catch(() => {})

// Before metadata loads, the element holds a currentTime write as its default playback start position, applies it on
// loadedmetadata and reports it from the getter, so seeking a loading source needs no queue of our own.
const show = (positionMs: number, autoplay: boolean) => {
  const target = media()
  const { index, offsetMs } = locateTrack(tracks, positionMs)
  trackIndex = index
  if (target.getAttribute("src") !== srcs[index]) target.src = srcs[index]
  target.currentTime = offsetMs / 1000
  if (autoplay) play()
}

const positionMs = () => trackStartMs(tracks, trackIndex) + media().currentTime * 1000

// The page runs everything around the element, so it plays only while the page runs.
export const htmlAudioOutput: AudioOutput = {
  positionMs,
  // Play on a finished book starts it again.
  setPlaying: (shouldPlay: boolean) => {
    if (!shouldPlay) return media().pause()
    if (media().ended && trackIndex === srcs.length - 1) show(0, true)
    else play()
  },
  load: (loaded, at, autoplay) => {
    srcs = loaded.srcs
    tracks = loaded.book.tracks
    show(at, autoplay)
  },
  seek: at => show(at, !media().paused),
  unload: () => {
    const target = media()
    srcs = []
    tracks = []
    trackIndex = 0
    target.pause()
    target.removeAttribute("src")
    target.load()
  },
  setSpeed: (speed: number) => {
    media().defaultPlaybackRate = speed
    media().playbackRate = speed
  },
  setVolume: (level: number) => {
    media().volume = clamp01(level)
  },
  snapshot: (): PlaybackSnapshot => {
    const target = media()
    return {
      positionMs: positionMs(),
      paused: target.paused,
      loading: !target.paused && (target.seeking || target.readyState < HTMLMediaElement.HAVE_FUTURE_DATA),
      volume: target.volume,
      speed: target.playbackRate,
    }
  },
  subscribe: (onChange: () => void) => {
    const target = media()
    EVENTS.forEach(event => target.addEventListener(event, onChange))
    return () => EVENTS.forEach(event => target.removeEventListener(event, onChange))
  },
  on: (event: PlaybackEvent, handler: () => void) => {
    const target = media()
    const name = event === "ended" ? BOOK_ENDED : event
    target.addEventListener(name, handler)
    return () => target.removeEventListener(name, handler)
  },
}
