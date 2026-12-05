import type { JobProgress } from "./job-progress"
import type { JobType } from "./job-type"
import type { TaskError } from "./task-error"

export interface JobSummary {
  createdAt: string
  detail: string | null
  errors: Array<TaskError>
  finishedAt: string | null
  parentId: number | null
  progress: JobProgress
  queue: string
  startedAt: string | null
  type: JobType
}
