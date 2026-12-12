import { UUID } from "@dewey/client"
import { AuthorEdit } from "@dewey/components/author/author-edit"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useAuthor } from "@dewey/queries/resource-queries"

export const EditAuthorOutlet = ({ libraryId, authorId }: { libraryId: UUID; authorId: UUID }) => {
  const { data: author } = useAuthor(libraryId, authorId)
  return (
    author && (
      <EditPage back={`/libraries/${libraryId}/authors/${authorId}`}>
        <AuthorEdit author={author} />
      </EditPage>
    )
  )
}
