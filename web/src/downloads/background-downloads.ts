import { UUID } from "@dewey/client"
import { DOWNLOADS, DownloadJob, DownloadOutcome, jobKey, JOBS } from "./background-download-protocol"
import type { RunningDownload, StoredBook } from "./offline-book-files"

type Job = DownloadJob<StoredBook>
type Outcome = DownloadOutcome<StoredBook>
export type FileToFetch = { id: UUID; url: string; name: string; size: number }

// The fetch finishes in whichever worker is active then, and one from before background downloads would drop the
// files. Only a worker that handles them creates the job cache when it activates.
const manager = async () => {
  const registration = await navigator.serviceWorker?.getRegistration()
  const worker = registration?.active
  if (!worker || !registration.backgroundFetch || !(await caches.has(DOWNLOADS))) return undefined
  return { worker, backgroundFetch: registration.backgroundFetch }
}

const jobs = () => caches.open(DOWNLOADS)

// Chrome collects a registration nothing holds, and its progress listener with it, so the waiter keeps it until the
// download settles.
const waiting = new Map<
  string,
  { resolve: (record: StoredBook) => void; reject: (error: Error) => void; fetch?: BackgroundFetchRegistration }
>()

// A download can settle between the worker listing it and its waiter being set, so the outcome waits for it.
const unclaimed = new Map<string, Outcome>()

const deliver = (outcome: Outcome) => {
  const waiter = waiting.get(outcome.dir)
  if (!waiter) return void unclaimed.set(outcome.dir, outcome)
  waiting.delete(outcome.dir)
  if (outcome.type === "ready") waiter.resolve(outcome.record)
  else waiter.reject(new Error(outcome.type === "failed" ? outcome.error : "The download was cancelled"))
}

let channel: BroadcastChannel | undefined

const listen = () =>
  (channel ??= Object.assign(new BroadcastChannel(DOWNLOADS), {
    onmessage: ({ data }: MessageEvent<Outcome>) => deliver(data),
  }))

const settled = (dir: string) => {
  listen()
  return new Promise<StoredBook>((resolve, reject) => {
    waiting.set(dir, { resolve, reject })
    const outcome = unclaimed.get(dir)
    unclaimed.delete(dir)
    if (outcome) deliver(outcome)
  })
}

const fraction = (fetch: BackgroundFetchRegistration) =>
  fetch.downloadTotal > 0 ? fetch.downloaded / fetch.downloadTotal : 0

const follow = (fetch: BackgroundFetchRegistration, onProgress: (fraction: number) => void) => {
  const waiter = waiting.get(fetch.id)
  if (!waiter) return
  waiter.fetch = fetch
  fetch.addEventListener("progress", () => onProgress(fraction(fetch)))
}

export const backgroundDownloads = {
  available: async () => (await manager()) !== undefined,

  // The lock tells the worker the job is being started, not cut off, until the fetch exists.
  start: async (
    record: StoredBook,
    files: FileToFetch[],
    downloadTotal: number,
    authorization: string,
    onProgress: (fraction: number) => void,
    signal: AbortSignal
  ): Promise<StoredBook> => {
    const { backgroundFetch } = (await manager())!
    const { dir } = record.files
    const requests = files.map(({ url }) => new Request(url, { headers: { Authorization: authorization } }))
    const job: Job = {
      dir,
      title: record.book.title,
      files: Object.fromEntries(files.map(({ name }, index) => [requests[index].url, name])),
      record,
    }
    const done = settled(dir)
    await navigator.locks.request(jobKey(dir), async () => {
      if (signal.aborted) return deliver({ dir, type: "cancelled" })
      await jobs().then(cache => cache.put(jobKey(dir), Response.json(job)))
      try {
        const fetch = await backgroundFetch.fetch(dir, requests, {
          title: record.book.title,
          icons: [{ src: "/pwa-192x192.png", sizes: "192x192", type: "image/png" }],
          downloadTotal,
        })
        follow(fetch, onProgress)
        if (signal.aborted) await fetch.abort()
        else signal.addEventListener("abort", () => void fetch.abort())
      } catch (error) {
        await jobs().then(cache => cache.delete(jobKey(dir)))
        deliver({ dir, type: "failed", error: String(error) })
      }
    })
    return done
  },

  running: async (onProgress: (bookId: UUID, fraction: number) => void): Promise<RunningDownload[]> => {
    const background = await manager()
    if (!background) return []
    listen()
    const { port1, port2 } = new MessageChannel()
    const listed = await new Promise<Job[]>(resolve => {
      port1.onmessage = ({ data }) => resolve(data as Job[])
      background.worker.postMessage(JOBS, [port2])
    }).finally(() => port1.close())
    return Promise.all(
      listed.map(async job => {
        const done = settled(job.dir)
        const fetch = await background.backgroundFetch.get(job.dir)
        if (fetch) follow(fetch, progress => onProgress(job.record.book.id, progress))
        // A download the worker is already storing has no fetch left to abort. It settles as ready, and finish()
        // removes it like any cancelled download.
        const cancel = () => void fetch?.abort()
        return { record: job.record, progress: fetch ? fraction(fetch) : 1, done, cancel }
      })
    )
  },

  cancelAll: async () => {
    const background = await manager()
    if (!background) return
    const { backgroundFetch } = background
    for (const id of await backgroundFetch.getIds()) await backgroundFetch.get(id).then(fetch => fetch?.abort())
  },
}
