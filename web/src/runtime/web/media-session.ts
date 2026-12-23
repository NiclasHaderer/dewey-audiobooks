import type { Chapter } from "@dewey/client"
import { coverPath } from "@dewey/client/media-paths"
import { localUrl } from "@dewey/downloads/book-downloads-store"
import { SKIP_BACK, SKIP_FORWARD } from "@dewey/playback/playback-constants"
import { PlaybackState, PlayingBook, usePlayback } from "@dewey/playback/playback-store"
import { chapterTitle, locateChapter } from "@dewey/playback/sections"
import { host } from "../host"

interface MediaControls {
  setActionHandler: (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => void
  setMetadata: (metadata: MediaMetadataInit | null) => void
  setPlaybackState: (state: MediaSessionPlaybackState) => void
  setPositionState: (state: MediaPositionState) => void
}

// Chapter buttons only on Android, whose notification shows them beside the skip buttons. iOS replaces the skip
// buttons with them, and skipping by seconds is what an audiobook needs from the lock screen.
const chapterHandlers: [MediaSessionAction, MediaSessionActionHandler][] = /Android/.test(navigator.userAgent)
  ? [
      ["previoustrack", () => host().playback.previous()],
      ["nexttrack", () => host().playback.next()],
    ]
  : []

const handlers: [MediaSessionAction, MediaSessionActionHandler][] = [
  ["play", () => host().playback.setPlaying(true)],
  ["pause", () => host().playback.setPlaying(false)],
  ["stop", () => host().playback.stop()],
  ["seekbackward", details => host().playback.skip(-(details.seekOffset ?? SKIP_BACK))],
  ["seekforward", details => host().playback.skip(details.seekOffset ?? SKIP_FORWARD)],
  ["seekto", details => details.seekTime !== undefined && host().timeline.seek(details.seekTime)],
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

const mediaControls = (): MediaControls | undefined =>
  "mediaSession" in navigator ? browserControls(navigator.mediaSession) : undefined

const describe = (book: PlayingBook, located: ReturnType<typeof locateChapter> | undefined): MediaMetadataInit => ({
  title: located?.chapter ? chapterTitle(located.chapter, located.index) : book.title,
  artist: book.authors.map(author => author.name).join(", "),
  album: book.title,
  artwork: book.coverID ? [{ src: localUrl(book.coverID) ?? host().server.url(coverPath(book.coverID)) }] : [],
})

const showPosition = (controls: MediaControls, { book, speed }: PlaybackState) => {
  const { position, duration } = host().timeline.current()
  if (!book || !Number.isFinite(duration) || duration <= 0) return
  controls.setPositionState({
    duration,
    position: Math.min(Math.max(position, 0), duration),
    playbackRate: speed,
  })
}

export const connectMediaSession = () => {
  const controls = mediaControls()
  if (!controls) return () => {}
  for (const [action, handler] of handlers) controls.setActionHandler(action, handler)

  let described: { book: PlayingBook | null; chapter: Chapter | undefined } | undefined
  const sync = (state: PlaybackState) => {
    const located = state.book ? locateChapter(state.book, state.positionMs) : undefined
    if (state.book !== described?.book || located?.chapter !== described.chapter) {
      controls.setMetadata(state.book && describe(state.book, located))
      described = { book: state.book, chapter: located?.chapter }
    }
    controls.setPlaybackState(!state.book ? "none" : state.paused ? "paused" : "playing")
    showPosition(controls, state)
  }

  sync(usePlayback.getState())
  const unsubscribe = usePlayback.subscribe(sync)
  const unsubscribeSettings = host().timeline.onSettingsChange(() => showPosition(controls, usePlayback.getState()))
  return () => {
    unsubscribe()
    unsubscribeSettings()
    for (const [action] of handlers) controls.setActionHandler(action, null)
    controls.setMetadata(null)
  }
}
