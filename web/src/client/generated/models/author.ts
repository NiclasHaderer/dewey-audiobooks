import type { Image } from "./image"
import type { UUID } from "./uuid"

export interface Author {
  addedAt: string
  biography: string | null
  birthDate: string | null
  bornIn: string | null
  deathDate: string | null
  id: UUID
  image: Image | null
  libraryId: UUID
  name: string
  provider: string | null
  providerID: string | null
  website: string | null
}
