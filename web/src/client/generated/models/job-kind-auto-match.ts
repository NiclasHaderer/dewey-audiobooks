import type { UUID } from "./uuid"

export interface JobKindAutoMatch {
  type: "auto-match"
  libraryId: UUID | null
  rematch: boolean
}
