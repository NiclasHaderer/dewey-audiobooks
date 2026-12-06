import type { UUID } from "./uuid"

export interface JobSubjectFile {
  type: "file"
  libraryId: UUID | null
  path: string
}
