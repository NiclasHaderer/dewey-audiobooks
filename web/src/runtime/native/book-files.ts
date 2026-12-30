import { Capacitor } from "@capacitor/core"
import { planFiles } from "@dewey/downloads/download-plan"
import type { OfflineBookFiles, OnProgress, RunningDownload, StoredBook } from "../book-files"
import { host } from "../host"
import { native, NativeStoredBook } from "./plugins"

const BookFiles = native.bookFiles

const progressListeners = new Map<string, OnProgress>()

let listening: Promise<unknown> | undefined

const listen = () => {
  if (listening) return listening
  host().downloads.onWifiOnlyChange(wifiOnly => void BookFiles.restart({ wifiOnly }))
  return (listening = BookFiles.addListener("progress", ({ dir, progress, waiting }) =>
    progressListeners.get(dir)?.(progress, waiting)
  ))
}

const fromNative = ({ record, unsyncedPositionMs }: NativeStoredBook): StoredBook => ({
  ...(JSON.parse(record) as StoredBook),
  unsynced: unsyncedPositionMs === undefined ? undefined : { positionMs: unsyncedPositionMs },
})

const settled = (dir: string) =>
  BookFiles.settled({ dir })
    .then(fromNative)
    .finally(() => progressListeners.delete(dir))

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
    await BookFiles.download({
      dir,
      title: stored.book.title,
      record: JSON.stringify(stored),
      files: files.map(({ name, url, size }) => ({ name, url, size })),
      wifiOnly: host().downloads.wifiOnly(),
    })
    if (signal.aborted) await BookFiles.cancel({ dir })
    else signal.addEventListener("abort", () => void BookFiles.cancel({ dir }), { once: true })
    return settled(dir)
  },

  running: async onProgress => {
    await listen()
    const { downloads } = await BookFiles.running()
    return downloads.map(({ dir, record, progress, waiting }): RunningDownload => {
      const stored = JSON.parse(record) as StoredBook
      progressListeners.set(dir, (...update) => onProgress(stored.book.id, ...update))
      return { record: stored, progress, waiting, done: settled(dir), cancel: () => void BookFiles.cancel({ dir }) }
    })
  },

  save: stored => BookFiles.save({ dir: stored.files.dir, record: JSON.stringify({ ...stored, unsynced: undefined }) }),

  load: async () => (await BookFiles.load()).books.map(fromNative),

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
