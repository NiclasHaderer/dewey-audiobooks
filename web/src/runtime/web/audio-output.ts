import type { Track } from "@dewey/client"
import { trackPath } from "@dewey/client/media-paths"
import { localUrl } from "@dewey/downloads/book-downloads-store"
import { locateTrack, trackStartMs } from "@dewey/playback/sections"
import type { AudioOutput, PlaybackEvent, PlaybackSnapshot } from "../audio-output"
import { host } from "../host"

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

let tracks: Track[] = []
let trackIndex = 0

// Looked up each time, because a download can finish or be removed while the book plays.
const srcOf = ({ id }: Track) => localUrl(id) ?? host().server.url(trackPath(id))

const clamp01 = (value: number) => Math.min(1, Math.max(0, value))

// The end of a file moves on to the next one, so only the last one ends the book. This listener comes before any
// other, so they all see the position already in the next file.
const media = (): HTMLAudioElement => {
  if (element) return element
  const created = document.createElement("audio")
  created.addEventListener("ended", () => {
    if (trackIndex < tracks.length - 1) show(trackStartMs(tracks, trackIndex + 1), true)
    else created.dispatchEvent(new Event(BOOK_ENDED))
  })
  // The browser only holds the next few seconds of a large file, so a track whose download was removed runs dry. So
  // does a stream that loses its connection, and by then the track may be downloaded.
  created.addEventListener("waiting", () => {
    if (created.getAttribute("src") !== srcOf(tracks[trackIndex])) show(positionMs(), true)
  })
  // The browser does not pause audio that fails to load. While paused, nobody is waiting for it, and playing tries again.
  created.addEventListener("error", () => {
    if (created.paused) return
    created.pause()
    created.dispatchEvent(new Event("failed"))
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
  const src = srcOf(tracks[index])
  if (target.error || target.getAttribute("src") !== src) target.src = src
  target.currentTime = offsetMs / 1000
  if (autoplay) play()
}

const positionMs = () => trackStartMs(tracks, trackIndex) + media().currentTime * 1000

export const webAudioOutput: AudioOutput = {
  positionMs,
  setPlaying: (shouldPlay: boolean) => {
    if (!shouldPlay) return media().pause()
    if (media().ended && trackIndex === tracks.length - 1) show(0, true)
    else if (media().error) show(positionMs(), true)
    else play()
  },
  load: (book, at, autoplay) => {
    tracks = book.tracks
    show(at, autoplay)
  },
  seek: at => show(at, !media().paused),
  unload: () => {
    const target = media()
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
