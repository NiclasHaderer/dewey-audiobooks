import type { Book } from "./book"
import type { Image } from "./image"
import type { NamedId } from "./named-id"
import type { SeriesField } from "./series-field"
import type { UUID } from "./uuid"
import type { YearRange } from "./year-range"

export interface SeriesDetailed {
  addedAt: string
  authors: Array<NamedId>
  bookCovers: Array<Image>
  books: Array<Book>
  cover: Image | null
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
