import { Chapter } from "@dewey/client"
import { isNativeApp } from "@dewey/client/server"
import { coverSrc } from "@dewey/downloads"
import { appSettings } from "@dewey/state/app-settings"
import type { MediaControls } from "./audio-output"
import { nativeMediaControls } from "./native-audio-output"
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

const browserControls = (session: MediaSession): MediaControls => ({
  setActionHandler: (action, handler) => {
    // Browsers throw for actions they do not know.
    try {
      session.setActionHandler(action, handler)
    } catch {
      return
    }
  },
  setMetadata: metadata => (session.metadata = metadata && new MediaMetadata(metadata)),
  setPlaybackState: state => (session.playbackState = state),
  setPositionState: state => session.setPositionState(state),
})

const mediaControls = (): MediaControls | undefined => {
  if (isNativeApp) return nativeMediaControls
  return "mediaSession" in navigator ? browserControls(navigator.mediaSession) : undefined
}

const describe = (book: PlayingBook, located: ReturnType<typeof locateChapter> | undefined): MediaMetadataInit => ({
  title: located?.chapter ? chapterTitle(located.chapter, located.index) : book.title,
  artist: book.authors.map(author => author.name).join(", "),
  album: book.title,
  artwork: book.coverID ? [{ src: coverSrc(book.coverID) }] : [],
})

const showPosition = (controls: MediaControls, { book, speed }: PlaybackState) => {
  const { position, duration } = timeline(wholeBookSetting())
  if (!book || !Number.isFinite(duration) || duration <= 0) return
  controls.setPositionState({
    duration,
    position: Math.min(Math.max(position, 0), duration),
    playbackRate: speed,
  })
}

export const connectMediaSession = () => {
  const controls = mediaControls()
  if (!controls) return
  for (const [action, handler] of handlers) controls.setActionHandler(action, handler)

  let described: { book: PlayingBook | null; chapter: Chapter | undefined } | undefined
  const sync = (state: PlaybackState) => {
    const located = state.book ? locateChapter(state.book, playingPositionMs(state)) : undefined
    if (state.book !== described?.book || located?.chapter !== described.chapter) {
      controls.setMetadata(state.book && describe(state.book, located))
      described = { book: state.book, chapter: located?.chapter }
    }
    controls.setPlaybackState(!state.book ? "none" : state.paused ? "paused" : "playing")
    showPosition(controls, state)
  }

  sync(usePlayback.getState())
  const unsubscribe = usePlayback.subscribe(sync)
  const unsubscribeSettings = appSettings.subscribe(() => showPosition(controls, usePlayback.getState()))
  return () => {
    unsubscribe()
    unsubscribeSettings()
    for (const [action] of handlers) controls.setActionHandler(action, null)
    controls.setMetadata(null)
  }
}
