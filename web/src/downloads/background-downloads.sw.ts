import { claim, DOWNLOADS, DownloadJob, DownloadOutcome, jobKey, PING } from "./background-download-protocol"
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

const readJob = async (dir: string): Promise<Job | undefined> => {
  const response = await caches.open(DOWNLOADS).then(cache => cache.match(jobKey(dir)))
  return response ? ((await response.json()) as Job) : undefined
}

const settle = async (outcome: Outcome) => {
  await claim(outcome.dir)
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
  if (!(await claim(job.dir))) return { dir: job.dir, type: "cancelled" }
  await writeRecord(dir, job.record)
  return { dir: job.dir, type: "ready", record: job.record }
}

const succeed = async (event: BackgroundFetchUpdateUIEvent) => {
  const job = await readJob(event.registration.id)
  if (!job) return
  const outcome = await store(event.registration, job).catch((error): Outcome => ({
    dir: job.dir,
    type: "failed",
    error: String(error),
  }))
  if (outcome.type !== "ready")
    await booksDir(false)
      .then(books => books.removeEntry(job.dir, { recursive: true }))
      .catch(() => undefined)
  if (outcome.type !== "cancelled")
    await event.updateUI({ title: `${outcome.type === "ready" ? "Downloaded" : "Could not download"} ${job.title}` })
  await settle(outcome)
}

const fail = async (event: BackgroundFetchUpdateUIEvent) => {
  const job = await readJob(event.registration.id)
  if (job) await event.updateUI({ title: `Could not download ${job.title}` })
  await settle({ dir: event.registration.id, type: "failed", error: event.registration.failureReason })
}

const openDownloads = async () => {
  const windows = await self.clients.matchAll({ type: "window" })
  if (windows[0]) await windows[0].focus()
  else await self.clients.openWindow("/downloads")
}

export const handleBackgroundDownloads = () => {
  self.addEventListener("backgroundfetchsuccess", event => event.waitUntil(succeed(event)))
  self.addEventListener("backgroundfetchfail", event => event.waitUntil(fail(event)))
  self.addEventListener("backgroundfetchabort", event =>
    event.waitUntil(settle({ dir: event.registration.id, type: "cancelled" }))
  )
  self.addEventListener("backgroundfetchclick", event => event.waitUntil(openDownloads()))
  self.addEventListener("message", (event: ExtendableMessageEvent) => {
    if (event.data === PING) event.ports[0]?.postMessage(PING)
  })
}
