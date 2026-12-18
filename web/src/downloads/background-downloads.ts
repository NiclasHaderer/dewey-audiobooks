import { renewedAuthorizationHeader, unwrap } from "@dewey/client"
import { DOWNLOADS, DownloadJob, DownloadOutcome, jobKey, JOBS } from "./background-download-protocol"
import { downloadOutcomes } from "./download-outcomes"
import type { BookDownloader, RunningDownload, StoredBook } from "./offline-book-files"
import { planDownload, writing } from "./opfs-book-storage"

type Job = DownloadJob<StoredBook>
type Outcome = DownloadOutcome<StoredBook>

const jobs = () => caches.open(DOWNLOADS)

const outcomes = downloadOutcomes()
const { deliver } = outcomes

let channel: BroadcastChannel | undefined

const listen = () =>
  (channel ??= Object.assign(new BroadcastChannel(DOWNLOADS), {
    onmessage: ({ data }: MessageEvent<Outcome>) => deliver(data),
  }))

const settled = (dir: string) => {
  listen()
  return outcomes.settled(dir)
}

const fraction = (fetch: BackgroundFetchRegistration) =>
  fetch.downloadTotal > 0 ? fetch.downloaded / fetch.downloadTotal : 0

// Chrome collects a registration nothing holds, and its progress listener with it, so it is held until the download
// settles.
const follow = (fetch: BackgroundFetchRegistration, onProgress: (fraction: number) => void) => {
  if (!outcomes.hold(fetch.id, fetch)) return
  fetch.addEventListener("progress", () => onProgress(fraction(fetch)))
}

export const backgroundDownloader: BookDownloader = {
  // The service worker is only registered in production builds, so the dev server downloads in the page.
  supported:
    import.meta.env.PROD &&
    typeof navigator !== "undefined" &&
    "serviceWorker" in navigator &&
    "BackgroundFetchManager" in globalThis,

  // The lock tells the worker the job is being started, not cut off, until the fetch exists.
  download: async (record, onProgress, signal) => {
    const { stored, files, total } = await planDownload(record)
    const { dir } = stored.files
    return writing(dir, async () => {
      // A worker that never activates leaves ready pending, and the download must still be cancellable then.
      signal.throwIfAborted()
      const cancelled = new Promise<never>((_, reject) =>
        signal.addEventListener("abort", () => reject(new Error("The download was cancelled")), { once: true })
      )
      const { backgroundFetch } = await Promise.race([navigator.serviceWorker.ready, cancelled])
      const authorization = await unwrap(renewedAuthorizationHeader())
      const requests = files.map(({ url }) => new Request(url, { headers: { Authorization: authorization } }))
      const job: Job = {
        dir,
        title: stored.book.title,
        files: Object.fromEntries(files.map(({ name }, index) => [requests[index].url, name])),
        record: stored,
      }
      const done = settled(dir)
      await navigator.locks.request(jobKey(dir), async () => {
        if (signal.aborted) return deliver({ dir, type: "cancelled" })
        await jobs().then(cache => cache.put(jobKey(dir), Response.json(job)))
        try {
          const fetch = await backgroundFetch!.fetch(dir, requests, {
            title: stored.book.title,
            icons: [{ src: "/pwa-192x192.png", sizes: "192x192", type: "image/png" }],
            downloadTotal: total,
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
    })
  },

  // Without an active worker there is nothing that could still be downloading, and waiting for one would hold up
  // listing the finished downloads.
  running: async onProgress => {
    const registration = await navigator.serviceWorker.getRegistration()
    const worker = registration?.active
    if (!worker) return []
    listen()
    const { port1, port2 } = new MessageChannel()
    const listed = await new Promise<Job[]>(resolve => {
      port1.onmessage = ({ data }) => resolve(data as Job[])
      worker.postMessage(JOBS, [port2])
    }).finally(() => port1.close())
    return Promise.all(
      listed.map(async (job): Promise<RunningDownload> => {
        const done = writing(job.dir, () => settled(job.dir))
        const fetch = await registration.backgroundFetch!.get(job.dir)
        if (fetch) follow(fetch, progress => onProgress(job.record.book.id, progress))
        // A download the worker is already storing has no fetch left to abort. It settles as ready, and finish()
        // removes it like any cancelled download.
        const cancel = () => void fetch?.abort()
        return { record: job.record, progress: fetch ? fraction(fetch) : 1, done, cancel }
      })
    )
  },

  cancelAll: async () => {
    const backgroundFetch = (await navigator.serviceWorker.getRegistration())?.backgroundFetch
    if (!backgroundFetch) return
    for (const id of await backgroundFetch.getIds()) await backgroundFetch.get(id).then(fetch => fetch?.abort())
  },
}
