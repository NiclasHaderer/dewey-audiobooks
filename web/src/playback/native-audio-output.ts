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

// The plugin takes calls in order, but a load first waits for the authorization, and nothing may overtake it.
let queue: Promise<unknown> = Promise.resolve()
const send = (call: () => Promise<unknown>) => void (queue = queue.then(call).catch(console.error))

// The module is loaded in the browser too, where the plugin does not exist.
if (isNativeApp) {
  void Audio.addListener("change", ({ snapshot, event }) => {
    state = { ...snapshot, duration: snapshot.duration ?? NaN }
    changeListeners.forEach(listener => listener())
    if (event) eventHandlers.get(event)?.forEach(handler => handler())
  })
  void Audio.addListener("action", ({ action, seekTime }) => actionHandlers.get(action)?.({ action, seekTime }))
  // The player opens new requests long after a load, after a seek or a pause, so it takes every renewed token.
  useSession.subscribe(({ accessTokenStr }) => {
    if (accessTokenStr) send(() => Audio.authorize({ authorization: bearerHeader(accessTokenStr) }))
  })
}

// Seeks and loads show at once, as they do on an <audio> element, before the player reports back.
const moveTo = (seconds: number) => {
  state = { ...state, currentTime: seconds }
}

// Plays in the app's own Media3 service, so the book keeps playing with the app in the background and shows in the
// notification, on the lock screen and to Bluetooth devices.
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
  // The player shows its own state.
  setPlaybackState: () => {},
  // The player moves the position along by itself, so it only needs where its file sits in the timeline, which changes
  // with the file or the timeline setting.
  setPositionState: ({ duration = 0, position = 0 }) => {
    const timeline = { duration, offset: Math.round((position - state.currentTime) * 1000) / 1000 }
    if (placed?.duration === timeline.duration && placed.offset === timeline.offset) return
    placed = timeline
    send(() => Audio.place({ timeline }))
  },
}
