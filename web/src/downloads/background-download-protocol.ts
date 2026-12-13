// The job outlives the page that started the download, so it carries everything the worker needs to store the files.
// Deleting it claims the download: the page does so to cancel, the worker before it writes the record, and only one
// of them can succeed.
export const DOWNLOADS = "dewey-book-downloads"

export interface DownloadJob<R> {
  dir: string
  title: string
  // Keyed by absolute URL, since that is what the worker reads from each fetched request.
  files: Record<string, string>
  record: R
}

export type DownloadOutcome<R> = { dir: string } & (
  { type: "ready"; record: R } | { type: "failed"; error: string } | { type: "cancelled" }
)

export const PING = "dewey-downloads-ping"

export const jobKey = (dir: string) => `/background-downloads/${dir}`

export const claim = async (dir: string) => (await caches.open(DOWNLOADS)).delete(jobKey(dir))
