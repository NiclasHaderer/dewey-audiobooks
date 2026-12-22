import type { Api, BookDetailed, useSession } from "@dewey/client"
import type { serverOrigin, serverUrl } from "@dewey/client/server"
import type { authorizationHeader, authorizedFetch } from "@dewey/client/session"
import type { playback } from "@dewey/playback"
import type { BookRef } from "./book-files"

// What the runtime needs from code that is built on the runtime. Importing more than its types would crash the app at
// startup, because such code already reads the runtime while its modules load, for example the login from the storage.
export interface Host {
  server: {
    origin: typeof serverOrigin
    url: typeof serverUrl
    authorization: typeof authorizationHeader
    fetch: typeof authorizedFetch
    onSessionChange: typeof useSession.subscribe
    setBookProgress: typeof Api.setBookProgress
    // The one this build is made for.
    apiVersion: typeof Api.apiVersion
    getApiVersion: typeof Api.getApiVersion
  }
  playback: typeof playback
  // What the lock screen shows as its seek bar, in seconds.
  timeline: {
    current: () => { position: number; duration: number }
    seek: (seconds: number) => void
    onSettingsChange: (onChange: () => void) => () => void
  }
  library: {
    book: (book: BookRef, options?: { fresh: boolean }) => Promise<BookDetailed>
    refreshBook: (book: BookRef) => Promise<void>
    refreshContinueListening: () => Promise<void>
    refreshPlayState: () => Promise<void>
  }
  downloads: {
    wifiOnly: () => boolean
    onWifiOnlyChange: (onChange: (wifiOnly: boolean) => void) => () => void
  }
}

let current: Host | undefined

export const setHost = (host: Host) => {
  current = host
}

export const host = (): Host => current!
