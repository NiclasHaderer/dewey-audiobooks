import type { UUID } from "./uuid"

export interface JobKindFileImports {
  type: "file-imports"
  libraryId: UUID | null
}
