import type { JobType } from "./job-type"
import type { UUID } from "./uuid"

export interface StartJobs {
  libraryIds: Array<UUID> | null
  type: JobType
}
