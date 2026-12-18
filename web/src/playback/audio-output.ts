export interface PlaybackSnapshot {
  paused: boolean
  loading: boolean
  currentTime: number
  duration: number
  volume: number
  speed: number
}

export type PlaybackEvent = "timeupdate" | "play" | "pause" | "seeked" | "ended"

// What the notification and lock screen show of the playing book, and the actions they offer.
export interface MediaControls {
  setActionHandler: (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => void
  setMetadata: (metadata: MediaMetadataInit | null) => void
  setPlaybackState: (state: MediaSessionPlaybackState) => void
  setPositionState: (state: MediaPositionState) => void
}

export interface AudioOutput {
  currentTime: () => number
  duration: () => number
  play: () => void
  pause: () => void
  setPlaying: (shouldPlay: boolean) => void
  seek: (seconds: number) => void
  load: (src: string, seekSeconds: number, autoplay: boolean) => void
  unload: () => void
  setSpeed: (speed: number) => void
  setVolume: (level: number) => void
  snapshot: () => PlaybackSnapshot
  subscribe: (onChange: () => void) => () => void
  on: (event: PlaybackEvent, handler: () => void) => () => void
}
