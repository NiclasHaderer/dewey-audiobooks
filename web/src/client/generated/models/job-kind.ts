import type { JobKindAutoMatch } from "./job-kind-auto-match"
import type { JobKindFileImports } from "./job-kind-file-imports"
import type { JobKindScan } from "./job-kind-scan"

export type JobKind = JobKindAutoMatch | JobKindFileImports | JobKindScan
