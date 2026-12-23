import type { AudioOutput } from "./audio-output"
import type { BookRef, OfflineBookFiles } from "./book-files"
import type { BookKeeper } from "./book-keeper"
import type { Host } from "./host"

export type AppStorage = Pick<Storage, "getItem" | "setItem" | "removeItem">

export interface PlayStates {
  // "sent" once the server has the position, "kept" while a downloaded book waits to send it.
  setPosition: (book: BookRef, positionMs: number) => Promise<"sent" | "kept">
  flush: (book: BookRef) => Promise<void>
}

export interface LocalNetwork {
  isGranted: () => Promise<{ granted: boolean }>
  request: () => Promise<{ granted: boolean }>
}

// Everything that works differently in the browser and in the app. No other code knows which of the two it runs in.
export interface AppRuntime {
  // Runs before the page is shown. Only the storage can be used before.
  start: (host: Host) => Promise<void>
  // Runs once the page is on the screen for the first time.
  onRendered: () => void
  storage: AppStorage
  audio: AudioOutput
  keeper: BookKeeper
  bookFiles: OfflineBookFiles
  playStates: PlayStates
  localNetwork: LocalNetwork
  // The app asks for the server's address at login. A page in the browser comes from its server.
  asksForServer: boolean
  // Whether downloads can wait for Wi-Fi. A page in the browser cannot tell which network it is on.
  canDownloadOnWifiOnly: boolean
  // Whether every page can be opened without the network.
  hasPagesOffline: () => boolean
  // Deletes what was kept from the server, other than the downloads and the storage.
  clearCaches: () => Promise<void>
}
