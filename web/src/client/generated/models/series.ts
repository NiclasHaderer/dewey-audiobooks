import type { Image } from "./image"
import type { NamedId } from "./named-id"
import type { UUID } from "./uuid"

export interface Series {
  addedAt: string
  authors: Array<NamedId>
  bookCovers: Array<Image>
  cover: Image | null
  description: string | null
  genres: Array<string>
  id: UUID
  libraryId: UUID
  primaryWorks: number | null
  provider: string | null
  providerID: string | null
  title: string
  totalBooks: number | null
}
