import type { UUID } from "./uuid"

export interface StartJobsScan {
  type: "scan"
  libraryIds: Array<UUID> | null
  reanalyze: boolean
}
