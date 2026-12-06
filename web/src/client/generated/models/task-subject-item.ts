import type { MatchableEntity } from "./matchable-entity"
import type { UUID } from "./uuid"

export interface TaskSubjectItem {
  type: "item"
  entity: MatchableEntity
  id: UUID
  libraryId: UUID
}
