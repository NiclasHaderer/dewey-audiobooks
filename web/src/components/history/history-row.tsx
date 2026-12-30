import { FC, ReactNode } from "react"
import { Book } from "@dewey/client"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { Link } from "@dewey/components/link.tsx"
import { Item, ItemActions, ItemContent, ItemDescription, ItemMedia, ItemTitle } from "@dewey/components/ui/item"
import { entityHref } from "@dewey/lib/entity-href"

export const HistoryRow: FC<{ book: Book | null; description: ReactNode; children?: ReactNode }> = ({
  book,
  description,
  children,
}) => (
  <div role="listitem" className="-mx-3">
    <Item className="no-touch:hover:bg-muted has-[a:active]:bg-muted has-[a:focus-visible]:ring-ring/50 relative has-[a:focus-visible]:ring-3">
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
