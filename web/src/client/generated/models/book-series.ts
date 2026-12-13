import type { UUID } from "./uuid"

export interface BookSeries {
  id: UUID
  index: number | null
  title: string
}
