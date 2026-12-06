import type { JobKind } from "./job-kind"
import type { JobProgress } from "./job-progress"
import type { TaskError } from "./task-error"

export interface JobSummary {
  createdAt: string
  errors: Array<TaskError>
  finishedAt: string | null
  kind: JobKind
  parentId: number | null
  progress: JobProgress
  startedAt: string | null
}
