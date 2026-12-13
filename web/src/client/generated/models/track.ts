import type { TitledId } from "./titled-id"
import type { UUID } from "./uuid"

export interface Track {
  book: TitledId
  durationMs: number
  fileModifiedAt: string
  id: UUID
  sizeBytes: number
  title: string
  trackNr: number
}
