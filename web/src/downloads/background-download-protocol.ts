export const DOWNLOADS = "dewey-book-downloads"

// The job outlives the page that started the download, so it carries everything the worker needs to store the files.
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

export const JOBS = "dewey-download-jobs"

export const jobKey = (dir: string) => `/background-downloads/${dir}`
