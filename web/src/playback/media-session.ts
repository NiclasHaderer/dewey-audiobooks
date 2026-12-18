import { Chapter } from "@dewey/client"
import { coverSrc } from "@dewey/downloads"
import { appSettings } from "@dewey/state/app-settings"
import { playback, SKIP_BACK, SKIP_FORWARD } from "./playback-actions"
import { PlaybackState, PlayingBook, playingPositionMs, usePlayback } from "./playback-store"
import { chapterTitle, locateChapter } from "./sections"
import { seekTimeline, timeline, wholeBookSetting } from "./timeline"

// Chapter buttons only on Android, whose notification shows them beside the skip buttons. iOS replaces the skip
// buttons with them, and skipping by seconds is what an audiobook needs from the lock screen.
const chapterHandlers: [MediaSessionAction, MediaSessionActionHandler][] = /Android/.test(navigator.userAgent)
  ? [
      ["previoustrack", () => playback.previous()],
      ["nexttrack", () => playback.next()],
    ]
  : []

const handlers: [MediaSessionAction, MediaSessionActionHandler][] = [
  ["play", () => playback.setPlaying(true)],
  ["pause", () => playback.setPlaying(false)],
  ["stop", () => playback.stop()],
  ["seekbackward", details => playback.skip(-(details.seekOffset ?? SKIP_BACK))],
  ["seekforward", details => playback.skip(details.seekOffset ?? SKIP_FORWARD)],
  ["seekto", details => details.seekTime !== undefined && seekTimeline(wholeBookSetting(), details.seekTime)],
  ...chapterHandlers,
]

const setHandler = (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => {
  // Browsers throw for actions they do not know.
  try {
    navigator.mediaSession.setActionHandler(action, handler)
  } catch {
    return
  }
}

const describe = (book: PlayingBook, located: ReturnType<typeof locateChapter> | undefined): MediaMetadata =>
  new MediaMetadata({
    title: located?.chapter ? chapterTitle(located.chapter, located.index) : book.title,
    artist: book.authors.map(author => author.name).join(", "),
    album: book.title,
    artwork: book.coverID ? [{ src: coverSrc(book.coverID) }] : [],
  })

const showPosition = ({ book, speed }: PlaybackState) => {
  const { position, duration } = timeline(wholeBookSetting())
  if (!book || !Number.isFinite(duration) || duration <= 0) return
  navigator.mediaSession.setPositionState({
    duration,
    position: Math.min(Math.max(position, 0), duration),
    playbackRate: speed,
  })
}

export const connectMediaSession = () => {
  if (!("mediaSession" in navigator)) return
  const session = navigator.mediaSession
  for (const [action, handler] of handlers) setHandler(action, handler)

  let described: { book: PlayingBook | null; chapter: Chapter | undefined } | undefined
  const sync = (state: PlaybackState) => {
    const located = state.book ? locateChapter(state.book, playingPositionMs(state)) : undefined
    if (state.book !== described?.book || located?.chapter !== described.chapter) {
      session.metadata = state.book && describe(state.book, located)
      described = { book: state.book, chapter: located?.chapter }
    }
    session.playbackState = !state.book ? "none" : state.paused ? "paused" : "playing"
    showPosition(state)
  }

  sync(usePlayback.getState())
  const unsubscribe = usePlayback.subscribe(sync)
  const unsubscribeSettings = appSettings.subscribe(() => showPosition(usePlayback.getState()))
  return () => {
    unsubscribe()
    unsubscribeSettings()
    for (const [action] of handlers) setHandler(action, null)
    session.metadata = null
  }
}
