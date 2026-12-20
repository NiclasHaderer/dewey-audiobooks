import { Capacitor, registerPlugin } from "@capacitor/core"
import { renewedAuthorizationHeader, unwrap, UUID } from "@dewey/client"
import { bearerHeader, useSession } from "@dewey/client/session"
import type { DownloadOutcome } from "./background-download-protocol"
import { downloadOutcomes } from "./download-outcomes"
import { planFiles } from "./download-plan"
import type { OfflineBookFiles, RunningDownload, StoredBook } from "./offline-book-files"

type Outcome = DownloadOutcome<StoredBook>

interface BookFilesPlugin {
  download: (options: {
    dir: string
    title: string
    record: string
    files: { name: string; url: string; size: number }[]
    authorization: string
  }) => Promise<void>
  running: () => Promise<{ downloads: { dir: string; record: string; progress: number }[] }>
  cancel: (options: { dir: string }) => Promise<void>
  save: (options: { dir: string; record: string }) => Promise<void>
  load: () => Promise<{ records: string[] }>
  open: (options: {
    dir: string
    names: Record<UUID, string>
  }) => Promise<{ paths: Record<UUID, string>; bytes: number }>
  remove: (options: { dir: string }) => Promise<void>
  clearAll: () => Promise<void>
  available: () => Promise<{ bytes: number }>
  authorize: (options: { authorization: string }) => Promise<void>
  addListener(event: "progress", listener: (event: { dir: string; progress: number }) => void): Promise<unknown>
  addListener(event: "outcome", listener: (event: Outcome) => void): Promise<unknown>
}

const BookFiles = registerPlugin<BookFilesPlugin>("BookFiles")

const progressListeners = new Map<string, (fraction: number) => void>()

const outcomes = downloadOutcomes()

let listening: Promise<unknown> | undefined

// A download can wait for the network longer than a token lives, so running downloads get every renewed one.
const authorizeRunning = () =>
  useSession.subscribe(({ accessTokenStr }) => {
    if (accessTokenStr) void BookFiles.authorize({ authorization: bearerHeader(accessTokenStr) })
  })

const listen = () => {
  if (listening) return listening
  authorizeRunning()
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
    const { stored, files } = planFiles(record)
    const { dir } = stored.files
    signal.throwIfAborted()
    const authorization = await unwrap(renewedAuthorizationHeader())
    progressListeners.set(dir, onProgress)
    const done = settled(dir)
    await BookFiles.download({
      dir,
      title: stored.book.title,
      record: JSON.stringify(stored),
      files: files.map(({ name, url, size }) => ({ name, url, size })),
      authorization,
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
    const urls = Object.fromEntries(Object.entries(paths).map(([id, path]) => [id, Capacitor.convertFileSrc(path)]))
    return { urls, bytes }
  },

  remove: ({ dir }) => BookFiles.remove({ dir }),

  clearAll: () => BookFiles.clearAll(),

  availableBytes: async () => (await BookFiles.available()).bytes,
}
