import type { MatchableEntity } from "./matchable-entity"
import type { UUID } from "./uuid"

export interface JobSubjectItem {
  type: "item"
  entity: MatchableEntity
  id: UUID
  libraryId: UUID
}
