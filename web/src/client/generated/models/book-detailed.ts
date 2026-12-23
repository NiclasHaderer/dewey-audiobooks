import type { BookField } from "./book-field"
import type { BookSeries } from "./book-series"
import type { Chapter } from "./chapter"
import type { ImagePreview } from "./image-preview"
import type { MetadataLanguage } from "./metadata-language"
import type { NamedId } from "./named-id"
import type { PlayStatus } from "./play-status"
import type { Track } from "./track"
import type { UUID } from "./uuid"

export interface BookDetailed {
  addedAt: string
  asin: string | null
  authors: Array<NamedId>
  chapters: Array<Chapter>
  coverID: UUID | null
  coverPreview: ImagePreview | null
  coverSizeBytes: number | null
  description: string | null
  durationMs: number
  genres: Array<string>
  id: UUID
  isbn: string | null
  language: MetadataLanguage | null
  libraryId: UUID
  locked: Array<BookField>
  narrators: Array<string>
  positionMs: number
  provider: string | null
  providerID: string | null
  providerRating: number | null
  publisher: string | null
  releaseDate: string | null
  series: Array<BookSeries>
  status: PlayStatus
  title: string
  tracks: Array<Track>
  userRating: number | null
}
