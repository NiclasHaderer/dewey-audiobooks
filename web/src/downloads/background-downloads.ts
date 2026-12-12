import { UUID } from "@dewey/client"
import { claim, DOWNLOADS, DownloadJob, DownloadOutcome, jobKey, PING } from "./background-download-protocol"
import type { RunningDownload, StoredBook } from "./offline-book-files"

type Job = DownloadJob<StoredBook>
export type FileToFetch = { url: string; name: string }

const answers = (worker: ServiceWorker): Promise<boolean> => {
  const { port1, port2 } = new MessageChannel()
  return new Promise<boolean>(resolve => {
    port1.onmessage = ({ data }) => resolve(data === PING)
    setTimeout(() => resolve(false), 1000)
    worker.postMessage(PING, [port2])
  }).finally(() => port1.close())
}

const answering = new WeakMap<ServiceWorker, Promise<boolean>>()

// The fetch finishes in whichever worker is active then, and one from before background downloads would drop the
// files. Without a worker that answers, as in development, downloads run in the page instead.
const manager = async () => {
  const registration = await navigator.serviceWorker?.getRegistration()
  const worker = registration?.active
  if (!worker || !registration.backgroundFetch) return undefined
  if (!answering.has(worker)) answering.set(worker, answers(worker))
  return (await answering.get(worker)) ? registration.backgroundFetch : undefined
}

// Chrome collects a registration nothing holds, and its progress listener with it, so the waiter keeps it until the
// download settles.
const waiting = new Map<
  string,
  { resolve: (record: StoredBook) => void; reject: (error: Error) => void; fetch?: BackgroundFetchRegistration }
>()

let channel: BroadcastChannel | undefined

const settled = (dir: string) => {
  channel ??= Object.assign(new BroadcastChannel(DOWNLOADS), {
    onmessage: ({ data }: MessageEvent<DownloadOutcome<StoredBook>>) => {
      const waiter = waiting.get(data.dir)
      waiting.delete(data.dir)
      if (data.type === "ready") waiter?.resolve(data.record)
      else waiter?.reject(new Error(data.type === "failed" ? data.error : "The download was cancelled"))
    },
  })
  return new Promise<StoredBook>((resolve, reject) => waiting.set(dir, { resolve, reject }))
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

const jobs = async (): Promise<Job[]> =>
  Promise.all((await (await caches.open(DOWNLOADS)).matchAll()).map(response => response.json() as Promise<Job>))

// A worker that claimed the job first reports the book ready, and the waiter, still there, hands it on to be removed
// like any download cancelled in the page.
const cancelJobs = async (cancelled: Job[]) => {
  const backgroundFetch = await manager()
  for (const { dir } of cancelled) {
    if (!(await claim(dir))) continue
    await backgroundFetch?.get(dir).then(fetch => fetch?.abort())
    waiting.get(dir)?.reject(new Error("The download was cancelled"))
    waiting.delete(dir)
  }
}

// A download cancelled while its sizes are asked for has no job yet to remove.
const preparing = new Map<UUID, string>()

export const backgroundDownloads = {
  available: async () => (await manager()) !== undefined,

  start: async (
    record: StoredBook,
    files: FileToFetch[],
    authorization: string,
    onProgress: (fraction: number) => void
  ): Promise<StoredBook> => {
    const backgroundFetch = (await manager())!
    const { dir } = record.files
    const requests = files.map(({ url }) => new Request(url, { headers: { Authorization: authorization } }))
    const job: Job = {
      dir,
      title: record.book.title,
      files: Object.fromEntries(files.map(({ name }, index) => [requests[index].url, name])),
      record,
    }
    preparing.set(record.book.id, dir)
    const total = await downloadTotal(requests).finally(() => {
      if (preparing.get(record.book.id) === dir) preparing.delete(record.book.id)
      else throw new Error("The download was cancelled")
    })
    await caches.open(DOWNLOADS).then(cache => cache.put(jobKey(dir), Response.json(job)))
    const done = settled(dir)
    try {
      const fetch = await backgroundFetch.fetch(dir, requests, {
        title: record.book.title,
        icons: [{ src: "/pwa-192x192.png", sizes: "192x192", type: "image/png" }],
        downloadTotal: total,
      })
      follow(fetch, onProgress)
    } catch (error) {
      waiting.delete(dir)
      await claim(dir)
      throw error
    }
    return done
  },

  // A job outlives its fetch only while the worker stores the files, or when the browser stopped it halfway, which
  // nothing can tell apart from here. Either stays listed until it settles or is cancelled.
  running: async (onProgress: (bookId: UUID, fraction: number) => void): Promise<RunningDownload[]> => {
    const backgroundFetch = await manager()
    if (!backgroundFetch) return []
    const running: RunningDownload[] = []
    for (const job of await jobs()) {
      const done = settled(job.dir)
      const fetch = await backgroundFetch.get(job.dir)
      if (fetch) follow(fetch, progress => onProgress(job.record.book.id, progress))
      running.push({ record: job.record, progress: fetch ? fraction(fetch) : 1, done })
    }
    return running
  },

  cancel: async (bookId: UUID) => {
    preparing.delete(bookId)
    await cancelJobs((await jobs()).filter(job => job.record.book.id === bookId))
  },

  cancelAll: async () => {
    preparing.clear()
    await cancelJobs(await jobs())
  },
}
