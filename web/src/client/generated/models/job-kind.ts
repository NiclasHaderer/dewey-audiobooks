import type { JobKindAutoMatch } from "./job-kind-auto-match"
import type { JobKindFileChanges } from "./job-kind-file-changes"
import type { JobKindScan } from "./job-kind-scan"

export type JobKind = JobKindAutoMatch | JobKindFileChanges | JobKindScan
