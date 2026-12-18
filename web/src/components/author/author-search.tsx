import { FC, ReactNode, useState } from "react"
import { MetadataAuthor, UUID } from "@dewey/client"
import { MetadataResults } from "@dewey/components/generic/metadata-results"
import { MetadataSearchBar } from "@dewey/components/generic/metadata-search-bar"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { useAuthorMetadataSearch } from "@dewey/queries/metadata-queries"

export const AuthorSearch: FC<{
  authorSearch?: string | null | undefined
  libraryId: UUID
  searchNow?: boolean
  show: (results: MetadataAuthor[] | undefined, loading: boolean) => ReactNode
}> = ({ show, authorSearch, libraryId, searchNow }) => {
  const [author, setAuthor] = useState(authorSearch)
  const [submitted, setSubmitted] = useState<{ query: string } | null>(
    searchNow && authorSearch ? { query: authorSearch } : null
  )

  const { data: result, isFetching: loading } = useAuthorMetadataSearch(libraryId, submitted)

  const search = () => {
    if (!author) return
    setSubmitted({ query: author })
  }

  return (
    <>
      <MetadataSearchBar onSearch={search} loading={loading}>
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
      {show(result, loading)}
    </>
  )
}

export const AuthorResults: FC<{
  results: MetadataAuthor[] | undefined
  loading: boolean
  onSelect: (result: MetadataAuthor | null) => void
}> = ({ results, loading, onSelect }) => (
  <MetadataResults
    results={results}
    loading={loading}
    onSelect={onSelect}
    kind="person"
    title={author => author.name}
    subtitle={author => author.bornIn}
    image={author => author.imageURL}
  />
)
