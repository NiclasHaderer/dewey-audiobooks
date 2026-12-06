import type { JobSubject } from "./job-subject"

export interface TaskError {
  message: string
  subject: JobSubject | null
}
