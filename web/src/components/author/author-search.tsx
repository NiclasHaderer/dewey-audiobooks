import { FC, useState } from "react"
import { MetadataAuthor, UUID } from "@dewey/client"
import { MetadataResults } from "@dewey/components/generic/metadata-results"
import { MetadataSearchBar } from "@dewey/components/generic/metadata-search-bar"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { LoadingCards } from "@dewey/components/loading-card"
import { ResponsiveImage } from "@dewey/components/responsive-image"
import { useAuthorMetadataSearch } from "@dewey/queries/metadata-queries"

export const AuthorSearch: FC<{
  authorSearch?: string | null | undefined
  libraryId: UUID
  onSelect: (result: MetadataAuthor) => void
}> = ({ onSelect, authorSearch, libraryId }) => {
  const [author, setAuthor] = useState(authorSearch)
  const [submitted, setSubmitted] = useState<{ query: string } | null>(null)

  const { data: result, isFetching: loading } = useAuthorMetadataSearch(libraryId, submitted)

  const search = () => {
    if (!author) return
    setSubmitted({ query: author })
  }

  return (
    <>
      <MetadataSearchBar onSearch={search}>
        <div className="grow">
          <LabeledInput
            label="Author"
            onEnter={search}
            onValue={setAuthor}
            defaultValue={author}
            preventSubmit
            hideError
          />
        </div>
      </MetadataSearchBar>
      <div className="h-0 min-h-48 grow overflow-y-auto">
        {result ? (
          <MetadataResults
            results={result}
            onSelect={onSelect}
            title={author => author.name}
            description={author => author.biography}
            image={author =>
              author.imageURL ? (
                <ResponsiveImage
                  className="h-28 w-28 min-w-28 rounded-full bg-cover"
                  alt={author.name ?? "Cover"}
                  src={author.imageURL}
                />
              ) : null
            }
          />
        ) : null}
        {loading ? <LoadingCards amount={10} /> : null}
      </div>
    </>
  )
}
