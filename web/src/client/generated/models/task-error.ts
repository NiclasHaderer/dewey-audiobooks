import type { TaskSubject } from "./task-subject"

export interface TaskError {
  message: string
  subject: TaskSubject | null
}
