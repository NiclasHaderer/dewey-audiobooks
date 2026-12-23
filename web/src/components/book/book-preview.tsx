import { forwardRef, Fragment } from "react"
import { Book, UUID } from "@dewey/client"
import { BookActionsMenu, BookContextMenu } from "@dewey/components/book/book-actions"
import { DownloadBadge } from "@dewey/components/book/book-download"
import { GenericPreview } from "@dewey/components/generic/generic-preview.tsx"
import { Link } from "@dewey/components/link.tsx"
import { useCanPlay } from "@dewey/downloads"
import { entityHref } from "@dewey/lib/entity-href"
import { playback, useBookProgress } from "@dewey/playback"

interface BookPreviewProps extends Book {
  size?: "small" | "normal"
  className?: string
  inSeries?: UUID
  dismissable?: boolean
}

export const BookPreview = forwardRef<HTMLDivElement, BookPreviewProps>(
  ({ size = "normal", className = "", inSeries, dismissable, ...book }, ref) => {
    const { finished, inProgress, fraction } = useBookProgress(book)
    const canPlay = useCanPlay(book.id)
    const seriesIndex = book.series.find(series => series.id === inSeries)?.index ?? null
    return (
      <GenericPreview
        size={size}
        label={book.title}
        subtitle={book.authors.map((author, i) => (
          <Fragment key={author.id}>
            {i > 0 ? ", " : null}
            <Link
              href={entityHref("authors", book.libraryId, author.id, author.name)}
              className="hover:underline focus-visible:underline focus-visible:outline-none"
            >
              {author.name}
            </Link>
          </Fragment>
        ))}
        libraryId={book.libraryId}
        id={book.id}
        imageId={book.coverID}
        imagePreview={book.coverPreview}
        ref={ref}
        className={className}
        type="books"
        progress={inProgress ? fraction : undefined}
        finished={finished}
        badge={
          <>
            <DownloadBadge bookId={book.id} size="small" />
            {seriesIndex === null ? null : (
              <div className="absolute bottom-0 left-0 flex h-8 min-w-8 items-center justify-center rounded-tr-lg bg-black/65 px-2 text-sm font-semibold text-white/90 tabular-nums">
                #{seriesIndex}
              </div>
            )}
          </>
        }
        onPlay={canPlay ? () => void playback.play({ libraryId: book.libraryId, bookId: book.id }) : undefined}
        menu={
          <BookActionsMenu
            book={book}
            dismissable={dismissable}
            className="no-touch:group-hover:opacity-100 absolute right-1 bottom-2 bg-transparent! text-white/80 hover:text-white focus-visible:border-transparent focus-visible:text-white focus-visible:ring-0"
          />
        }
        contextMenu={target => <BookContextMenu book={book} dismissable={dismissable} target={target} />}
      />
    )
  }
)
