import type { UUID } from "./uuid"

export interface Image {
  blur: string | null
  height: number | null
  id: UUID
  width: number | null
}
