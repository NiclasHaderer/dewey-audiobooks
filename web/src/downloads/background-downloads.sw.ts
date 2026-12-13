import { DOWNLOADS, DownloadJob, DownloadOutcome, WorkerRequest } from "./background-download-protocol"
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
const jobKey = (dir: string) => `/background-downloads/${dir}`

// Pages only ask a worker that has Background Fetch, so every job has it.
const fetchOf = (dir: string) => self.registration.backgroundFetch!.get(dir)

const readJob = async (dir: string): Promise<Job | undefined> => {
  const response = await jobs().then(cache => cache.match(jobKey(dir)))
  return response ? ((await response.json()) as Job) : undefined
}

// A job without a fetch is either being started by a page, being stored here, or was cut off when the browser died
// during either. Only the last is in neither set.
const starting = new Set<string>()
const storing = new Map<string, { cancelled: boolean }>()

const settle = async (outcome: Outcome) => {
  starting.delete(outcome.dir)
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

// Marked as storing before the job is read, so a cancel in between cannot settle the job while it is stored anyway.
const succeed = async (event: BackgroundFetchUpdateUIEvent) => {
  const { id } = event.registration
  const state = { cancelled: false }
  storing.set(id, state)
  try {
    const job = await readJob(id)
    if (!job) return
    let outcome = await store(event.registration, job).catch((error): Outcome => ({
      dir: job.dir,
      type: "failed",
      error: String(error),
    }))
    if (state.cancelled) outcome = { dir: job.dir, type: "cancelled" }
    if (outcome.type !== "ready")
      await booksDir(false)
        .then(books => books.removeEntry(job.dir, { recursive: true }))
        .catch(() => undefined)
    if (outcome.type !== "cancelled")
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

// Files a fetch finishes after its job is gone are dropped.
const cancel = async (dir: string) => {
  const stored = storing.get(dir)
  if (stored) return void (stored.cancelled = true)
  await fetchOf(dir).then(fetch => fetch?.abort())
  await settle({ dir, type: "cancelled" })
}

// An interrupted download is still listed, so the page shows its book with the error instead of dropping it. Its
// folder has no record, so the page removes it like any unfinished one.
const list = async (): Promise<Job[]> => {
  const cache = await jobs()
  const all = await Promise.all((await cache.matchAll()).map(response => response.json() as Promise<Job>))
  for (const job of all)
    if (!starting.has(job.dir) && !storing.has(job.dir) && !(await fetchOf(job.dir)))
      await settle({ dir: job.dir, type: "failed", error: "The download was interrupted" })
  return all
}

const answer = async (request: WorkerRequest): Promise<unknown> => {
  switch (request.type) {
    case "start":
      starting.add(request.job.dir)
      return jobs().then(cache => cache.put(jobKey(request.job.dir), Response.json(request.job)))
    case "cancel":
      return cancel(request.dir)
    case "jobs":
      return list()
  }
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
    if (port) event.waitUntil(answer(event.data as WorkerRequest).then(reply => port.postMessage(reply ?? null)))
  })
}
