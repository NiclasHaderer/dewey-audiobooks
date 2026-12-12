// A background download outlives the page that started it, so everything the service worker needs to store its files
// travels in the job, which waits in this cache until the download settles. A job in the cache means its folder is
// being written. Deleting it claims the download: the page does so to cancel it, the worker before it writes the
// record, and only one of them can succeed.
export const DOWNLOADS = "dewey-book-downloads"

// The folder is new for every attempt, so it is the fetch id too.
export interface DownloadJob<R> {
  dir: string
  title: string
  // File names by absolute URL, the way the worker sees each fetched request.
  files: Record<string, string>
  record: R
}

export type DownloadOutcome<R> = { dir: string } & (
  { type: "ready"; record: R } | { type: "failed"; error: string } | { type: "cancelled" }
)

export const PING = "dewey-downloads-ping"

export const jobKey = (dir: string) => `/background-downloads/${dir}`

export const claim = async (dir: string) => (await caches.open(DOWNLOADS)).delete(jobKey(dir))
