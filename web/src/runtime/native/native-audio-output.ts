import { coverPath, trackPath } from "@dewey/client/media-paths"
import { RESTART_THRESHOLD, SKIP_BACK, SKIP_FORWARD } from "@dewey/playback/playback-constants"
import { NO_SLEEP, PlayingBook, SleepTimer } from "@dewey/playback/playback-store"
import { chapterTitle } from "@dewey/playback/sections"
import type { AudioOutput, PlaybackEvent, PlaybackSnapshot } from "../audio-output"
import { host } from "../host"
import { native, NativeBook, NativeSnapshot } from "./native-plugins"

// The minutes are the page's choice, which the player only knows as the time they run out.
let sleepMinutes: number | null = null

const fromNative = (snapshot: NativeSnapshot): PlaybackSnapshot => ({
  positionMs: snapshot.positionMs,
  paused: snapshot.paused,
  loading: snapshot.loading,
  volume: snapshot.volume,
  speed: snapshot.speed,
  sleep:
    snapshot.asleepAt === null && !snapshot.asleepAfterChapter
      ? NO_SLEEP
      : { minutes: sleepMinutes, endsAt: snapshot.asleepAt, afterChapter: snapshot.asleepAfterChapter },
})

let state: PlaybackSnapshot = { positionMs: 0, paused: true, loading: false, volume: 1, speed: 1 }

const changeListeners = new Set<() => void>()
const eventHandlers = new Map<PlaybackEvent, Set<() => void>>()

const fire = (event: PlaybackEvent) => eventHandlers.get(event)?.forEach(handler => handler())

// The plugin takes calls in order, and nothing may overtake a load.
let queue: Promise<unknown> = Promise.resolve()
const send = (call: () => Promise<unknown>) => void (queue = queue.then(call).catch(console.error))

export const connectNativeAudio = () =>
  native.audio.addListener("change", ({ snapshot, event, progress }) => {
    state = fromNative(snapshot)
    changeListeners.forEach(listener => listener())
    if (event === "progress") {
      if (progress === "sent") fire("synced")
      if (progress === "kept") fire("kept")
    } else if (event) fire(event)
  })

const moveTo = (positionMs: number) => {
  state = { ...state, positionMs }
}

// Only the server's addresses, because the player looks for downloaded files itself.
const nativeBook = (book: PlayingBook): NativeBook => ({
  libraryId: book.libraryId,
  id: book.id,
  title: book.title,
  artist: book.authors.map(author => author.name).join(", "),
  artwork: book.coverID ? host().server.url(coverPath(book.coverID)) : undefined,
  skipBackMs: SKIP_BACK * 1000,
  skipForwardMs: SKIP_FORWARD * 1000,
  restartMs: RESTART_THRESHOLD * 1000,
  tracks: book.tracks.map(({ id, durationMs }) => ({ uri: host().server.url(trackPath(id)), durationMs })),
  chapters: book.chapters.map((chapter, index) => ({
    startMs: chapter.startMs,
    endMs: chapter.endMs,
    title: chapterTitle(chapter, index),
  })),
  pageBook: book,
})

export const sleepNatively = ({ minutes, endsAt, afterChapter }: SleepTimer) => {
  sleepMinutes = minutes
  send(() => native.audio.sleep({ endsAt, afterChapter }))
}

export const playingNatively = async () => {
  const { snapshot, pageBook } = await native.audio.current()
  state = fromNative(snapshot)
  return pageBook
}

export const nativeAudioOutput: AudioOutput = {
  positionMs: () => state.positionMs,
  setPlaying: (playing: boolean) => send(() => native.audio.setPlaying({ playing })),
  load: (book, positionMs, autoplay) => {
    moveTo(positionMs)
    send(() => native.audio.load({ book: nativeBook(book), positionMs: Math.round(positionMs), autoplay }))
  },
  seek: positionMs => {
    moveTo(positionMs)
    send(() => native.audio.seek({ positionMs: Math.round(positionMs) }))
  },
  unload: (sync: boolean) => {
    moveTo(0)
    send(() => native.audio.unload({ sync }))
  },
  setSpeed: (speed: number) => send(() => native.audio.setSpeed({ speed })),
  setVolume: (level: number) => send(() => native.audio.setVolume({ volume: Math.min(1, Math.max(0, level)) })),
  snapshot: () => state,
  subscribe: (onChange: () => void) => {
    changeListeners.add(onChange)
    return () => changeListeners.delete(onChange)
  },
  on: (event: PlaybackEvent, handler: () => void) => {
    const handlers = eventHandlers.get(event) ?? new Set()
    eventHandlers.set(event, handlers.add(handler))
    return () => handlers.delete(handler)
  },
}
