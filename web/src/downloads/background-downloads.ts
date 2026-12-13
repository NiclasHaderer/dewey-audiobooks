import { UUID } from "@dewey/client"
import { DOWNLOADS, DownloadJob, DownloadOutcome, WorkerRequest } from "./background-download-protocol"
import type { RunningDownload, StoredBook } from "./offline-book-files"

type Job = DownloadJob<StoredBook>
type Outcome = DownloadOutcome<StoredBook>
export type FileToFetch = { url: string; name: string }

const ask = <T>(worker: ServiceWorker, request: WorkerRequest<StoredBook>): Promise<T> => {
  const { port1, port2 } = new MessageChannel()
  return new Promise<T>(resolve => {
    port1.onmessage = ({ data }) => resolve(data as T)
    worker.postMessage(request, [port2])
  }).finally(() => port1.close())
}

// The fetch finishes in whichever worker is active then, and one from before background downloads would drop the
// files. Only a worker that handles them creates the job cache when it activates.
const manager = async () => {
  const registration = await navigator.serviceWorker?.getRegistration()
  const worker = registration?.active
  if (!worker || !registration.backgroundFetch || !(await caches.has(DOWNLOADS))) return undefined
  return { worker, backgroundFetch: registration.backgroundFetch }
}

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

// Chrome aborts a fetch that downloads more than the total it was given, so the total is only set when the server
// states every size. Images ignore the range and answer whole, with their length.
const sizeOf = async (request: Request): Promise<number | undefined> => {
  const response = await fetch(request.url, {
    headers: { Authorization: request.headers.get("Authorization")!, Range: "bytes=0-0" },
  })
  await response.body?.cancel()
  const size =
    response.status === 206
      ? /\/(\d+)$/.exec(response.headers.get("Content-Range") ?? "")?.[1]
      : response.ok && response.headers.get("Content-Length")
  return size ? Number(size) : undefined
}

const downloadTotal = async (requests: Request[]) => {
  const sizes = await Promise.all(requests.map(sizeOf))
  return sizes.every(size => size !== undefined) ? sizes.reduce((sum, size) => sum + size, 0) : undefined
}

const cancelJobs = async (which: (job: Job) => boolean) => {
  const background = await manager()
  if (!background) return
  for (const job of await ask<Job[]>(background.worker, { type: "jobs" }))
    if (which(job)) await ask(background.worker, { type: "cancel", dir: job.dir })
}

// A download cancelled while its sizes are asked for or its fetch starts has no job or no fetch yet for the worker to
// cancel, so the start checks this once each exists.
const preparing = new Map<UUID, string>()

export const backgroundDownloads = {
  available: async () => (await manager()) !== undefined,

  start: async (
    record: StoredBook,
    files: FileToFetch[],
    authorization: string,
    onProgress: (fraction: number) => void
  ): Promise<StoredBook> => {
    const { worker, backgroundFetch } = (await manager())!
    const bookId = record.book.id
    const { dir } = record.files
    const requests = files.map(({ url }) => new Request(url, { headers: { Authorization: authorization } }))
    const job: Job = {
      dir,
      title: record.book.title,
      files: Object.fromEntries(files.map(({ name }, index) => [requests[index].url, name])),
      record,
    }
    preparing.set(bookId, dir)
    const wanted = () => preparing.get(bookId) === dir
    try {
      const total = await downloadTotal(requests)
      if (!wanted()) throw new Error("The download was cancelled")
      const done = settled(dir)
      await ask(worker, { type: "start", job })
      try {
        const fetch = await backgroundFetch.fetch(dir, requests, {
          title: record.book.title,
          icons: [{ src: "/pwa-192x192.png", sizes: "192x192", type: "image/png" }],
          downloadTotal: total,
        })
        follow(fetch, onProgress)
      } catch (error) {
        waiting.delete(dir)
        await ask(worker, { type: "cancel", dir })
        throw error
      }
      if (!wanted()) await ask(worker, { type: "cancel", dir })
      return done
    } finally {
      if (wanted()) preparing.delete(bookId)
    }
  },

  running: async (onProgress: (bookId: UUID, fraction: number) => void): Promise<RunningDownload[]> => {
    const background = await manager()
    if (!background) return []
    listen()
    const listed = await ask<Job[]>(background.worker, { type: "jobs" })
    return Promise.all(
      listed.map(async job => {
        const done = settled(job.dir)
        const fetch = await background.backgroundFetch.get(job.dir)
        if (fetch) follow(fetch, progress => onProgress(job.record.book.id, progress))
        return { record: job.record, progress: fetch ? fraction(fetch) : 1, done }
      })
    )
  },

  cancel: async (bookId: UUID) => {
    preparing.delete(bookId)
    await cancelJobs(job => job.record.book.id === bookId)
  },

  cancelAll: async () => {
    preparing.clear()
    await cancelJobs(() => true)
  },
}
