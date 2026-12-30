import { FC } from "react"
import { ListenedBook } from "@dewey/client"
import { HistoryRow } from "@dewey/components/history/history-row"
import { ItemGroup } from "@dewey/components/ui/item"
import { formatListened } from "@dewey/lib/listening-days"

export const BookRanking: FC<{ books: ListenedBook[] }> = ({ books }) => (
  <ItemGroup className="gap-1">
    {books.map(({ book, listenedMs }, index) => (
      <HistoryRow
        key={book.id}
        book={book}
        description={[`#${index + 1}`, ...book.authors.map(author => author.name)].join(", ")}
      >
        <div className="flex w-20 flex-col items-end gap-1.5 text-sm tabular-nums">
          {formatListened(listenedMs)}
          <div aria-hidden className="bg-muted h-1 w-full overflow-hidden rounded-full">
            <div
              className="bg-primary h-full rounded-full"
              style={{ width: `${(listenedMs / books[0].listenedMs) * 100}%` }}
            />
          </div>
        </div>
      </HistoryRow>
    ))}
  </ItemGroup>
)
