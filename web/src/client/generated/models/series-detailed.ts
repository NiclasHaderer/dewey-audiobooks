import type { Book } from "./book"
import type { ImagePreview } from "./image-preview"
import type { NamedId } from "./named-id"
import type { SeriesField } from "./series-field"
import type { UUID } from "./uuid"
import type { YearRange } from "./year-range"

export interface SeriesDetailed {
  addedAt: string
  authors: Array<NamedId>
  bookCoverIDs: Array<UUID>
  bookCoverPreviews: Array<ImagePreview | null>
  books: Array<Book>
  coverID: UUID | null
  coverPreview: ImagePreview | null
  description: string | null
  genres: Array<string>
  id: UUID
  libraryId: UUID
  locked: Array<SeriesField>
  narrators: Array<string>
  primaryWorks: number | null
  provider: string | null
  providerID: string | null
  title: string
  totalBooks: number | null
  yearRange: YearRange | null
}
