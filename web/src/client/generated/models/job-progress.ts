import type { JobStatus } from "./job-status"

export interface JobProgress {
  failed: number
  jobId: number
  status: JobStatus
  succeeded: number
  total: number
}
