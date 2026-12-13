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

// Pages only ask: the worker alone writes and removes jobs, so it alone decides how each download ends.
export type WorkerRequest<R = unknown> =
  { type: "start"; job: DownloadJob<R> } | { type: "cancel"; dir: string } | { type: "jobs" }
