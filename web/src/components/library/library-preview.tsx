import { FC, useDeferredValue } from "react"
import { UUID } from "@dewey/client"
import { AuthorPreview } from "@dewey/components/author/author-preview.tsx"
import { BookPreview } from "@dewey/components/book/book-preview.tsx"
import { PreviewSkeleton } from "@dewey/components/generic/preview-skeleton"
import { ScrollRow } from "@dewey/components/scroll-row"
import { SeriesPreview } from "@dewey/components/series/series-preview.tsx"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { useLibrary } from "@dewey/queries/library-queries"
import {
  useAuthorsPreview,
  useBooksPreview,
  useContinueListening,
  useSeriesPreview,
} from "@dewey/queries/resource-queries"

const PREVIEW_COUNT = 20
const ON_SCREEN_COUNT = 3
const PREVIEW_SPACING = "mx-3 align-top first:ml-0!"

const placeholders = (round?: boolean, subtitle?: boolean) =>
  Array.from({ length: 8 }, (_, index) => (
    <PreviewSkeleton key={index} size="small" round={round} subtitle={subtitle} className={PREVIEW_SPACING} />
  ))

export const LibraryPreview: FC<{ libraryId: UUID }> = ({ libraryId }) => {
  const libraryBooks = useBooksPreview(libraryId)
  const librarySeries = useSeriesPreview(libraryId)
  const libraryAuthors = useAuthorsPreview(libraryId)
  const continueListening = useContinueListening()
  const { data: library } = useLibrary(libraryId)
  usePageTitle(library?.name)
  // Mounting every preview of every row at once holds up the frame the page slides in, while each row only shows its
  // first few. The rest follow in a render React can interrupt, so it never blocks a frame for long.
  const settled = useDeferredValue(true, false)
  const count = settled ? PREVIEW_COUNT : ON_SCREEN_COUNT

  return (
    <div>
      {continueListening.length > 0 ? (
        <ScrollRow title="Continue listening">
          {(settled ? continueListening : continueListening.slice(0, ON_SCREEN_COUNT)).map(book => (
            <BookPreview size="small" {...book} className={PREVIEW_SPACING} key={book.id} />
          ))}
        </ScrollRow>
      ) : null}

      <ScrollRow title="Books" href={`/libraries/${libraryId}/books`}>
        {libraryBooks.isPending
          ? placeholders(false, true)
          : libraryBooks.items
              .slice(0, count)
              .map((book, index) => <BookPreview size="small" {...book} className={PREVIEW_SPACING} key={index} />)}
      </ScrollRow>

      <ScrollRow title="Series" href={`/libraries/${libraryId}/series`}>
        {librarySeries.isPending
          ? placeholders()
          : librarySeries.items
              .slice(0, count)
              .map((series, index) => (
                <SeriesPreview size="small" {...series} className={PREVIEW_SPACING} key={index} />
              ))}
      </ScrollRow>

      <ScrollRow title="Authors" href={`/libraries/${libraryId}/authors`}>
        {libraryAuthors.isPending
          ? placeholders(true)
          : libraryAuthors.items
              .slice(0, count)
              .map((author, index) => (
                <AuthorPreview size="small" {...author} className={PREVIEW_SPACING} key={index} />
              ))}
      </ScrollRow>
    </div>
  )
}
