import { DOWNLOADS, DownloadJob, DownloadOutcome, jobKey, JOBS } from "./background-download-protocol"
import { booksDir, writeFile, writeRecord } from "./book-folder"

declare global {
  interface BackgroundFetchEvent extends ExtendableEvent {
    readonly registration: BackgroundFetchRegistration
  }

  interface BackgroundFetchUpdateUIEvent extends BackgroundFetchEvent {
    updateUI(options?: BackgroundFetchUIOptions): Promise<void>
  }

  interface ServiceWorkerGlobalScopeEventMap {
    backgroundfetchsuccess: BackgroundFetchUpdateUIEvent
    backgroundfetchfail: BackgroundFetchUpdateUIEvent
    backgroundfetchabort: BackgroundFetchEvent
    backgroundfetchclick: BackgroundFetchEvent
  }
}

declare const self: ServiceWorkerGlobalScope

type Job = DownloadJob<unknown>
type Outcome = DownloadOutcome<unknown>

const channel = new BroadcastChannel(DOWNLOADS)

const jobs = () => caches.open(DOWNLOADS)

const readJob = async (dir: string): Promise<Job | undefined> => {
  const response = await jobs().then(cache => cache.match(jobKey(dir)))
  return response ? ((await response.json()) as Job) : undefined
}

const settle = async (outcome: Outcome) => {
  await jobs().then(cache => cache.delete(jobKey(outcome.dir)))
  channel.postMessage(outcome)
}

const store = async (registration: BackgroundFetchRegistration, job: Job): Promise<Outcome> => {
  const dir = await booksDir(true).then(books => books.getDirectoryHandle(job.dir, { create: true }))
  for (const record of await registration.matchAll()) {
    const response = await record.responseReady
    const name = job.files[record.request.url]
    if (!name || !response.ok || !response.body) throw new Error(`The server answered with ${response.status}`)
    await writeFile(dir, name, response.body)
  }
  await writeRecord(dir, job.record)
  return { dir: job.dir, type: "ready", record: job.record }
}

// Chrome drops a fetch whose success event the browser died during, without sending it again, so its job is left
// with neither a fetch nor anyone storing it.
const storing = new Set<string>()

const succeed = async (event: BackgroundFetchUpdateUIEvent) => {
  const { id } = event.registration
  storing.add(id)
  try {
    const job = await readJob(id)
    if (!job) return
    const outcome = await store(event.registration, job).catch((error): Outcome => ({
      dir: job.dir,
      type: "failed",
      error: String(error),
    }))
    if (outcome.type === "failed")
      await booksDir(false)
        .then(books => books.removeEntry(job.dir, { recursive: true }))
        .catch(() => undefined)
    await event.updateUI({ title: `${outcome.type === "ready" ? "Downloaded" : "Could not download"} ${job.title}` })
    await settle(outcome)
  } finally {
    storing.delete(id)
  }
}

const fail = async (event: BackgroundFetchUpdateUIEvent) => {
  const job = await readJob(event.registration.id)
  if (job) await event.updateUI({ title: `Could not download ${job.title}` })
  await settle({ dir: event.registration.id, type: "failed", error: event.registration.failureReason })
}

// A page holds the job's lock while it starts the fetch. The success event and this listing run in the same worker,
// so a job the worker is about to store is already marked.
const listJobs = async (): Promise<Job[]> => {
  const cache = await jobs()
  const all = await Promise.all((await cache.matchAll()).map(response => response.json() as Promise<Job>))
  const { held = [] } = await navigator.locks.query()
  for (const { dir } of all)
    if (
      !storing.has(dir) &&
      !held.some(lock => lock.name === jobKey(dir)) &&
      !(await self.registration.backgroundFetch!.get(dir))
    )
      await settle({ dir, type: "failed", error: "The download was interrupted" })
  return all
}

const openDownloads = async () => {
  const windows = await self.clients.matchAll({ type: "window" })
  if (windows[0]) await windows[0].focus()
  else await self.clients.openWindow("/downloads")
}

export const handleBackgroundDownloads = () => {
  self.addEventListener("activate", event => event.waitUntil(jobs()))
  self.addEventListener("backgroundfetchsuccess", event => event.waitUntil(succeed(event)))
  self.addEventListener("backgroundfetchfail", event => event.waitUntil(fail(event)))
  self.addEventListener("backgroundfetchabort", event =>
    event.waitUntil(settle({ dir: event.registration.id, type: "cancelled" }))
  )
  self.addEventListener("backgroundfetchclick", event => event.waitUntil(openDownloads()))
  self.addEventListener("message", (event: ExtendableMessageEvent) => {
    const port = event.ports[0]
    if (event.data === JOBS && port) event.waitUntil(listJobs().then(all => port.postMessage(all)))
  })
}
