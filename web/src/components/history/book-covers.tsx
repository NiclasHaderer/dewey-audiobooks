import { FC } from "react"
import { ListenedBook } from "@dewey/client"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { Link } from "@dewey/components/link"
import { entityHref } from "@dewey/lib/entity-href"
import { formatListened } from "@dewey/lib/listening-days"

export const COVERS_PER_ROW = 6

export const BookCovers: FC<{ books: ListenedBook[] }> = ({ books }) => (
  <ol className="grid grid-cols-[repeat(6,minmax(0,8rem))] gap-x-4 gap-y-6">
    {books.map(({ book, listenedMs }) => (
      <li key={book.id}>
        <Link href={entityHref("books", book.libraryId, book.id, book.title)} className="block text-sm">
          <CoverImage image={book.cover} className="mb-2 aspect-square w-full rounded-lg" alt="" />
          <span className="block truncate font-medium">{book.title}</span>
          <span className="text-muted-foreground text-xs tabular-nums">{formatListened(listenedMs)}</span>
        </Link>
      </li>
    ))}
  </ol>
)
