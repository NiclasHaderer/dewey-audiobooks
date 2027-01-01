import { FC, useLayoutEffect, useRef, useState } from "react"
import { ListenedBook } from "@dewey/client"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { Link } from "@dewey/components/link"
import { Button } from "@dewey/components/ui/button"
import { entityHref } from "@dewey/lib/entity-href"
import { formatListened } from "@dewey/lib/listening-days"

export const BookCovers: FC<{ books: ListenedBook[] }> = ({ books }) => {
  const listRef = useRef<HTMLOListElement>(null)
  const [columns, setColumns] = useState(0)
  const [all, setAll] = useState(false)

  useLayoutEffect(() => {
    const list = listRef.current
    if (!list) return
    const measure = () => setColumns(getComputedStyle(list).gridTemplateColumns.split(" ").length)
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(list)
    return () => observer.disconnect()
  }, [])

  return (
    <>
      <ol ref={listRef} className="grid grid-cols-[repeat(auto-fill,minmax(8rem,1fr))] gap-x-4 gap-y-6">
        {(all ? books : books.slice(0, columns)).map(({ book, listenedMs }) => (
          <li key={book.id}>
            <Link href={entityHref("books", book.libraryId, book.id, book.title)} className="block text-sm">
              <CoverImage image={book.cover} className="mb-2 aspect-square w-full rounded-lg" alt="" />
              <span className="block truncate font-medium">{book.title}</span>
              <span className="text-muted-foreground text-xs tabular-nums">{formatListened(listenedMs)}</span>
            </Link>
          </li>
        ))}
      </ol>
      {books.length > columns ? (
        <Button variant="ghost" className="mt-3 -ml-2.5" onPress={() => setAll(!all)}>
          {all ? "Show fewer" : `Show all ${books.length}`}
        </Button>
      ) : null}
    </>
  )
}
