import { UUID } from "@dewey/client"
import { BookEdit } from "@dewey/components/book/book-edit"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { entityHref } from "@dewey/lib/entity-href"
import { useBook } from "@dewey/queries/resource-queries"

export const EditBookOutlet = ({ libraryId, bookId }: { libraryId: UUID; bookId: UUID }) => {
  const { data: book } = useBook(libraryId, bookId)
  return (
    book && (
      <EditPage back={entityHref("books", libraryId, bookId, book.title)}>
        <BookEdit book={book} />
      </EditPage>
    )
  )
}
