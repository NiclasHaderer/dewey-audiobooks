import { CircleArrowDownIcon, ImageOffIcon, UserIcon } from "lucide-react"
import { FC } from "react"
import { LibrarySearchResult, UUID } from "@dewey/client"
import { Link } from "@dewey/components/link.tsx"
import { useCoverSrc, useBookDownload } from "@dewey/downloads"
import { entityHref } from "@dewey/lib/entity-href"

export const SearchResults: FC<{ search: LibrarySearchResult; onClose: () => void }> = ({ search, onClose }) => (
  <>
    {search.books.length || search.authors.length || search.series.length ? (
      <>
        {search.books.length ? (
          <>
            <h2 className="text-muted-foreground py-3 uppercase">Books</h2>
            <BookSearchResult books={search.books} onClose={onClose} />
          </>
        ) : null}
        {search.authors.length ? (
          <>
            <h2 className="text-muted-foreground py-3 uppercase">Authors</h2>
            <AuthorSearchResult authors={search.authors} onClose={onClose} />
          </>
        ) : null}
        {search.series.length ? (
          <>
            <h2 className="text-muted-foreground py-3 uppercase">Series</h2>
            <SeriesSearchResult series={search.series} onClose={onClose} />
          </>
        ) : null}
      </>
    ) : (
      <div>Nothing was found</div>
    )}
  </>
)

const DownloadDot: FC<{ bookId: UUID }> = ({ bookId }) => {
  const entry = useBookDownload(bookId)
  if (entry?.state !== "ready") return null
  return <CircleArrowDownIcon aria-label="Downloaded" className="text-muted-foreground size-4 shrink-0" />
}

const AuthorSearchResult: FC<{ authors: LibrarySearchResult["authors"]; onClose: () => void }> = ({
  authors,
  onClose,
}) => {
  const cover = useCoverSrc()
  return (
    <>
      {authors.map((author, i) => (
        <Link
          href={entityHref("authors", author.libraryId, author.id, author.name)}
          onClick={onClose}
          key={i}
          aria-label={author.name}
          className="hover:bg-muted no-touch:focus:bg-muted block rounded-md transition-colors"
        >
          <div className="flex items-center p-2">
            {author.imageID ? (
              <img className="h-8 w-8 rounded-full" src={cover(author.imageID)} alt="Author" />
            ) : (
              <UserIcon className="h-8 w-8 rounded-full" />
            )}
            <h4 className="pl-3">{author.name}</h4>
          </div>
        </Link>
      ))}
    </>
  )
}

const BookSearchResult: FC<{ books: LibrarySearchResult["books"]; onClose: () => void }> = ({ books, onClose }) => {
  const cover = useCoverSrc()
  return (
    <>
      {books.map((book, i) => (
        <Link
          href={entityHref("books", book.libraryId, book.id, book.title)}
          onClick={onClose}
          key={i}
          aria-label={book.title}
          className="hover:bg-muted no-touch:focus:bg-muted block rounded-md transition-colors"
        >
          <div className="flex items-center p-2">
            {book.coverID ? (
              <img className="h-8 w-8 rounded-md object-cover" src={cover(book.coverID)} alt={book.title} />
            ) : (
              <ImageOffIcon className="h-8 w-8 rounded-full" />
            )}
            <h4 className="min-w-0 grow truncate pl-3">{book.title}</h4>
            <DownloadDot bookId={book.id} />
          </div>
        </Link>
      ))}
    </>
  )
}

const SeriesSearchResult: FC<{ series: LibrarySearchResult["series"]; onClose: () => void }> = ({
  series,
  onClose,
}) => (
  <>
    {series.map((series, i) => (
      <Link
        href={entityHref("series", series.libraryId, series.id, series.title)}
        onClick={onClose}
        key={i}
        aria-label={series.title}
        className="hover:bg-muted no-touch:focus:bg-muted block rounded-md transition-colors"
      >
        <div className="flex items-center p-2">
          <ImageOffIcon className="h-8 w-8 rounded-md" />
          <h4 className="pl-3">{series.title}</h4>
        </div>
      </Link>
    ))}
  </>
)
