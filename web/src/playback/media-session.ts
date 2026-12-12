import { coverSrc } from "@dewey/downloads"
import { playback, SKIP_BACK, SKIP_FORWARD } from "./playback-actions"
import { PlaybackState, usePlayback } from "./playback-store"

// No previoustrack/nexttrack handlers: iOS shows track buttons instead of the skip buttons once those exist, and
// skipping by seconds is what an audiobook needs from the lock screen.
const handlers: [MediaSessionAction, MediaSessionActionHandler][] = [
  ["play", () => playback.setPlaying(true)],
  ["pause", () => playback.setPlaying(false)],
  ["stop", () => playback.stop()],
  ["seekbackward", details => playback.skip(-(details.seekOffset ?? SKIP_BACK))],
  ["seekforward", details => playback.skip(details.seekOffset ?? SKIP_FORWARD)],
  ["seekto", details => details.seekTime !== undefined && playback.seek(details.seekTime)],
]

const setHandler = (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => {
  // Browsers throw for actions they do not know.
  try {
    navigator.mediaSession.setActionHandler(action, handler)
  } catch {
    return
  }
}

const describe = ({ book, track }: PlaybackState): MediaMetadata | null =>
  book &&
  new MediaMetadata({
    title: book.tracks.length > 1 && track ? track.title : book.title,
    artist: book.authors.map(author => author.name).join(", "),
    album: book.title,
    artwork: book.coverID ? [{ src: coverSrc(book.coverID) }] : [],
  })

// The position is per track, the same timeline the seek bar and seekto use.
const showPosition = ({ book, currentTime, duration, speed }: PlaybackState) => {
  if (!book || !Number.isFinite(duration) || duration <= 0) return
  navigator.mediaSession.setPositionState({
    duration,
    position: Math.min(Math.max(currentTime, 0), duration),
    playbackRate: speed,
  })
}

export const connectMediaSession = () => {
  if (!("mediaSession" in navigator)) return
  const session = navigator.mediaSession
  for (const [action, handler] of handlers) setHandler(action, handler)

  const sync = (state: PlaybackState, previous?: PlaybackState) => {
    if (state.book !== previous?.book || state.track !== previous?.track) session.metadata = describe(state)
    session.playbackState = !state.book ? "none" : state.paused ? "paused" : "playing"
    showPosition(state)
  }

  sync(usePlayback.getState())
  const unsubscribe = usePlayback.subscribe(sync)
  return () => {
    unsubscribe()
    for (const [action] of handlers) setHandler(action, null)
    session.metadata = null
  }
}
