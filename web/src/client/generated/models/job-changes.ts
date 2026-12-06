import type { JobSummary } from "./job-summary"

export interface JobChanges {
  changed: Array<JobSummary>
  removed: Array<number>
}
