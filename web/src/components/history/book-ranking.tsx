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
        fill={listenedMs / books[0].listenedMs}
      >
        <span className="text-sm whitespace-nowrap tabular-nums">{formatListened(listenedMs)}</span>
      </HistoryRow>
    ))}
  </ItemGroup>
)
