import { FC, ReactNode } from "react"
import { Book } from "@dewey/client"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { Link } from "@dewey/components/link.tsx"
import { Item, ItemActions, ItemContent, ItemDescription, ItemMedia, ItemTitle } from "@dewey/components/ui/item"
import { entityHref } from "@dewey/lib/entity-href"

interface HistoryRowProps {
  book: Book | null
  description: ReactNode
  // How much of the row is filled, from 0 to 1
  fill?: number
  children?: ReactNode
}

export const HistoryRow: FC<HistoryRowProps> = ({ book, description, fill, children }) => (
  <div role="listitem" className="-mx-3">
    <Item className="no-touch:hover:bg-muted has-[a:active]:bg-muted has-[a:focus-visible]:ring-ring/50 relative isolate has-[a:focus-visible]:ring-3">
      {fill === undefined ? null : (
        <div
          aria-hidden
          className="bg-primary/10 absolute inset-y-0 left-0 -z-10 rounded-lg"
          style={{ width: `${fill * 100}%` }}
        />
      )}
      <ItemMedia variant="image" className="relative size-14 rounded-lg">
        <CoverImage image={book?.cover} className="size-full" iconClassName="size-5" alt="" />
      </ItemMedia>
      <ItemContent className="min-w-0">
        <ItemTitle className="w-auto">
          {book ? (
            <Link
              href={entityHref("books", book.libraryId, book.id, book.title)}
              className="truncate outline-none after:absolute after:inset-0"
            >
              {book.title}
            </Link>
          ) : (
            <span className="text-muted-foreground">Unknown book</span>
          )}
        </ItemTitle>
        <ItemDescription className="line-clamp-1 text-xs tabular-nums">{description}</ItemDescription>
      </ItemContent>
      {children ? <ItemActions>{children}</ItemActions> : null}
    </Item>
  </div>
)
