import type { StartableJob } from "./startable-job"
import type { UUID } from "./uuid"

export interface StartJobs {
  libraryIds: Array<UUID> | null
  type: StartableJob
}
