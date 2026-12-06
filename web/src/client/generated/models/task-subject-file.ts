import type { UUID } from "./uuid"

export interface TaskSubjectFile {
  type: "file"
  libraryId: UUID | null
  path: string
}
