import { UUID } from "@dewey/client"
import { AuthorEdit } from "@dewey/components/author/author-edit"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { entityHref } from "@dewey/lib/entity-href"
import { useAuthor } from "@dewey/queries/resource-queries"

export const EditAuthorOutlet = ({ libraryId, authorId }: { libraryId: UUID; authorId: UUID }) => {
  const { data: author } = useAuthor(libraryId, authorId)
  return (
    author && (
      <EditPage back={entityHref("authors", libraryId, authorId, author.name)}>
        <AuthorEdit author={author} />
      </EditPage>
    )
  )
}
