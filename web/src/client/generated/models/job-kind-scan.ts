import type { ScanReason } from "./scan-reason"
import type { UUID } from "./uuid"

export interface JobKindScan {
  type: "scan"
  libraryId: UUID
  reanalyze: boolean
  reason: ScanReason
}
