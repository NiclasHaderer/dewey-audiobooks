import { FC } from "react"
import { Author, AuthorUpdate, MetadataAuthor } from "@dewey/client"
import { GenericEdit, genericEditDialog } from "@dewey/components/generic/generic-edit.tsx"
import { coverCandidates } from "@dewey/components/input/cover-picker"
import { useUpdateAuthor } from "@dewey/queries/resource-queries"
import { fromFormDate } from "../../utils/utils"
import { AuthorForm } from "./author-form"
import { AuthorResults, AuthorSearch } from "./author-search"

const mergeMetaIntoAuthor = ({ ...author }: AuthorUpdate, meta: MetadataAuthor): AuthorUpdate => {
  author.biography = meta.biography || author.biography
  author.birthDate = meta.birthDate || author.birthDate
  author.deathDate = meta.deathDate || author.deathDate
  author.bornIn = meta.bornIn || author.bornIn
  author.name = meta.name || author.name
  author.provider = meta.id.provider
  author.providerID = meta.id.itemID
  author.website = meta.website || author.website
  return author
}

const authorToUpdateModel = (author: Author): AuthorUpdate => {
  return {
    biography: author.biography,
    birthDate: author.birthDate,
    bornIn: author.bornIn,
    deathDate: author.deathDate,
    image: author.image?.id ?? null,
    name: author.name,
    provider: author.provider,
    providerID: author.providerID,
    website: author.website,
  }
}

export const AuthorEdit: FC<{ author: Author }> = ({ author }) => {
  const updateAuthor = useUpdateAuthor()

  return (
    <GenericEdit
      title={`Edit ${author.name}`}
      initial={authorToUpdateModel(author)}
      options={{
        fromForm: {
          birthDate: fromFormDate,
          deathDate: fromFormDate,
        },
        validate: { name: name => !!name || "Name is required" },
      }}
      onSubmit={changes => updateAuthor.mutateAsync({ libraryId: author.libraryId, id: author.id, data: changes })}
      details={(form, cover) => <AuthorForm form={form} cover={cover} />}
      cover={{
        field: "image",
        kind: "person",
        alt: "author",
        search: (show, searchNow) => (
          <AuthorSearch
            searchNow={searchNow}
            libraryId={author.libraryId}
            authorSearch={author.name}
            show={(results, loading) =>
              show(
                coverCandidates(results, result => result.imageURL),
                loading
              )
            }
          />
        ),
      }}
      match={{
        labels: {
          name: "Name",
          biography: "Biography",
          birthDate: "Born",
          deathDate: "Died",
          bornIn: "Born in",
          website: "Website",
        },
        search: (form, onSelect) => (
          <AuthorSearch
            searchNow
            libraryId={author.libraryId}
            authorSearch={form.fields.name}
            show={(results, loading) => (
              <AuthorResults
                results={results}
                loading={loading}
                onSelect={authorMeta =>
                  onSelect(
                    authorMeta && {
                      id: authorMeta.id,
                      merge: fields => mergeMetaIntoAuthor(fields, authorMeta),
                      cover: authorMeta.imageURL,
                    }
                  )
                }
              />
            )}
          />
        ),
      }}
    />
  )
}

export const AuthorEditDialog = genericEditDialog(AuthorEdit)
