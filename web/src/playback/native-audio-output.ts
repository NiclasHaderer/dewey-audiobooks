import { registerPlugin } from "@capacitor/core"
import { authorizationHeader, unwrap } from "@dewey/client"
import { isNativeApp, nativeMediaUri } from "@dewey/client/server"
import { bearerHeader, useSession } from "@dewey/client/session"
import type { AudioOutput, MediaControls, PlaybackEvent, PlaybackSnapshot } from "./audio-output"

type NativeSnapshot = Omit<PlaybackSnapshot, "duration"> & { duration?: number }

interface AudioPlugin {
  load: (options: { src: string; seek: number; autoplay: boolean; authorization?: string }) => Promise<void>
  authorize: (options: { authorization: string }) => Promise<void>
  unload: () => Promise<void>
  setPlaying: (options: { playing: boolean }) => Promise<void>
  seek: (options: { seconds: number }) => Promise<void>
  setSpeed: (options: { speed: number }) => Promise<void>
  setVolume: (options: { volume: number }) => Promise<void>
  describe: (options: {
    metadata: { title?: string; artist?: string; album?: string; artwork?: string } | null
  }) => Promise<void>
  place: (options: { timeline: { duration: number; offset: number } | null }) => Promise<void>
  addListener(
    event: "change",
    listener: (change: { snapshot: NativeSnapshot; event?: PlaybackEvent }) => void
  ): Promise<unknown>
  addListener(
    event: "action",
    listener: (action: { action: MediaSessionAction; seekTime?: number }) => void
  ): Promise<unknown>
}

const Audio = registerPlugin<AudioPlugin>("Audio")

let state: PlaybackSnapshot = { paused: true, loading: false, currentTime: 0, duration: NaN, volume: 1, speed: 1 }

const changeListeners = new Set<() => void>()
const eventHandlers = new Map<PlaybackEvent, Set<() => void>>()
const actionHandlers = new Map<MediaSessionAction, MediaSessionActionHandler>()

// Loading a file waits for the token first. The queue makes sure that later calls, like a seek, don't overtake it.
let queue: Promise<unknown> = Promise.resolve()
const send = (call: () => Promise<unknown>) => void (queue = queue.then(call).catch(console.error))

// The browser loads this module too, but it doesn't have the plugin.
if (isNativeApp) {
  void Audio.addListener("change", ({ snapshot, event }) => {
    state = { ...snapshot, duration: snapshot.duration ?? NaN }
    changeListeners.forEach(listener => listener())
    if (event) eventHandlers.get(event)?.forEach(handler => handler())
  })
  void Audio.addListener("action", ({ action, seekTime }) => actionHandlers.get(action)?.({ action, seekTime }))
  // The player can send requests long after it loaded a file, for example after a seek, so it needs every new token.
  useSession.subscribe(({ accessTokenStr }) => {
    if (accessTokenStr) send(() => Audio.authorize({ authorization: bearerHeader(accessTokenStr) }))
  })
}

// Use the new position right away, like an <audio> element does, instead of waiting for the player to report it.
const moveTo = (seconds: number) => {
  state = { ...state, currentTime: seconds }
}

// Plays through the app's native player, so the book keeps playing when the app is in the background.
export const nativeAudioOutput: AudioOutput = {
  currentTime: () => state.currentTime,
  duration: () => state.duration,
  play: () => nativeAudioOutput.setPlaying(true),
  pause: () => nativeAudioOutput.setPlaying(false),
  setPlaying: (playing: boolean) => send(() => Audio.setPlaying({ playing })),
  seek: (seconds: number) => {
    moveTo(seconds)
    send(() => Audio.seek({ seconds }))
  },
  load: (src: string, seekSeconds: number, autoplay: boolean) => {
    moveTo(seekSeconds)
    const uri = nativeMediaUri(src)
    send(async () => {
      const authorization = uri.startsWith("file:") ? undefined : await unwrap(authorizationHeader())
      await Audio.load({ src: uri, seek: seekSeconds, autoplay, authorization })
    })
  },
  unload: () => {
    moveTo(0)
    send(() => Audio.unload())
  },
  setSpeed: (speed: number) => send(() => Audio.setSpeed({ speed })),
  setVolume: (level: number) => send(() => Audio.setVolume({ volume: Math.min(1, Math.max(0, level)) })),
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

let placed: { duration: number; offset: number } | undefined

export const nativeMediaControls: MediaControls = {
  setActionHandler: (action, handler) => {
    if (handler) actionHandlers.set(action, handler)
    else actionHandlers.delete(action)
  },
  setMetadata: metadata => {
    const artwork = metadata?.artwork?.[0]?.src
    send(() =>
      Audio.describe({
        metadata: metadata && { ...metadata, artwork: artwork === undefined ? undefined : nativeMediaUri(artwork) },
      })
    )
    if (!metadata) placed = undefined
  },
  // The notification gets this from the player itself.
  setPlaybackState: () => {},
  // The player keeps track of the position in its file. It only needs to know where that file starts on the timeline,
  // so there is nothing to send while that stays the same.
  setPositionState: ({ duration = 0, position = 0 }) => {
    const timeline = { duration, offset: Math.round((position - state.currentTime) * 1000) / 1000 }
    if (placed?.duration === timeline.duration && placed.offset === timeline.offset) return
    placed = timeline
    send(() => Audio.place({ timeline }))
  },
}
