import type { UUID } from "./uuid"

export interface StartJobsAutoMatch {
  type: "auto-match"
  libraryIds: Array<UUID> | null
  rematch: boolean
}
