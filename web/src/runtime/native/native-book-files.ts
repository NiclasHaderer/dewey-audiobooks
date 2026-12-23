import { Capacitor } from "@capacitor/core"
import { planFiles } from "@dewey/downloads/download-plan"
import { downloadOutcomes } from "../download-outcomes"
import { host } from "../host"
import type { OfflineBookFiles, RunningDownload, StoredBook } from "../offline-book-files"
import { native } from "./native-plugins"

const BookFiles = native.bookFiles

const progressListeners = new Map<string, (fraction: number) => void>()

const outcomes = downloadOutcomes()

let listening: Promise<unknown> | undefined

const retryAfterLogin = () =>
  host().server.onSessionChange((session, previous) => {
    if (session.loggedIn && !previous.loggedIn) void BookFiles.retryWaiting()
  })

const listen = () => {
  if (listening) return listening
  retryAfterLogin()
  return (listening = Promise.all([
    BookFiles.addListener("progress", ({ dir, progress }) => progressListeners.get(dir)?.(progress)),
    BookFiles.addListener("outcome", outcomes.deliver),
  ]))
}

const settled = (dir: string) => outcomes.settled(dir).finally(() => progressListeners.delete(dir))

// The app downloads through WorkManager, which keeps going while the app is closed, into folders of its own that the
// WebView reads through Capacitor's file route.
export const nativeBookFiles: OfflineBookFiles = {
  supported: true,

  download: async (record, onProgress, signal) => {
    await listen()
    const { stored, files } = planFiles(record, host().server.url)
    const { dir } = stored.files
    signal.throwIfAborted()
    progressListeners.set(dir, onProgress)
    const done = settled(dir)
    await BookFiles.download({
      dir,
      title: stored.book.title,
      record: JSON.stringify(stored),
      files: files.map(({ name, url, size }) => ({ name, url, size })),
    })
    if (signal.aborted) await BookFiles.cancel({ dir })
    else signal.addEventListener("abort", () => void BookFiles.cancel({ dir }), { once: true })
    return done
  },

  running: async onProgress => {
    await listen()
    const { downloads } = await BookFiles.running()
    return downloads.map(({ dir, record, progress }): RunningDownload => {
      const stored = JSON.parse(record) as StoredBook
      progressListeners.set(dir, fraction => onProgress(stored.book.id, fraction))
      return { record: stored, progress, done: settled(dir), cancel: () => void BookFiles.cancel({ dir }) }
    })
  },

  save: stored => BookFiles.save({ dir: stored.files.dir, record: JSON.stringify(stored) }),

  load: async () => (await BookFiles.load()).records.map(record => JSON.parse(record) as StoredBook),

  open: async ({ dir, names }) => {
    const { paths, bytes } = await BookFiles.open({ dir, names })
    const urls = Object.fromEntries(
      Object.entries(paths).map(([id, path]) => [id, Capacitor.convertFileSrc(`file://${path}`)])
    )
    return { urls, bytes }
  },

  remove: ({ dir }) => BookFiles.remove({ dir }),

  clearAll: () => BookFiles.clearAll(),

  availableBytes: async () => (await BookFiles.available()).bytes,
}
