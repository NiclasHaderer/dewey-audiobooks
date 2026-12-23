import type { AuthorField } from "./author-field"
import type { Book } from "./book"
import type { ImagePreview } from "./image-preview"
import type { Series } from "./series"
import type { UUID } from "./uuid"

export interface AuthorDetailed {
  addedAt: string
  biography: string | null
  birthDate: string | null
  books: Array<Book>
  bornIn: string | null
  deathDate: string | null
  id: UUID
  imageID: UUID | null
  imagePreview: ImagePreview | null
  imageSizeBytes: number | null
  libraryId: UUID
  locked: Array<AuthorField>
  name: string
  provider: string | null
  providerID: string | null
  series: Array<Series>
  website: string | null
}
