import type { ImagePreview } from "./image-preview"
import type { NamedId } from "./named-id"
import type { UUID } from "./uuid"

export interface Series {
  addedAt: string
  authors: Array<NamedId>
  bookCoverIDs: Array<UUID>
  bookCoverPreviews: Array<ImagePreview | null>
  coverID: UUID | null
  coverPreview: ImagePreview | null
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
