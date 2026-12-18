import { FC, ReactNode, useState } from "react"
import { MetadataBook, UUID } from "@dewey/client"
import { MetadataResults } from "@dewey/components/generic/metadata-results"
import { MetadataSearchBar } from "@dewey/components/generic/metadata-search-bar"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { useBookMetadataSearch } from "@dewey/queries/metadata-queries"

export const BookSearch: FC<{
  authors?: string[] | null | undefined
  book?: string | null | undefined
  libraryId: UUID
  searchNow?: boolean
  show: (results: MetadataBook[] | undefined, loading: boolean) => ReactNode
}> = ({ book: _book, authors: _authors, libraryId, show, searchNow }) => {
  const [authors, setAuthors] = useState(_authors?.join(", "))
  const [book, setBook] = useState(_book)
  const [submitted, setSubmitted] = useState<{ query: string; authorName: string | undefined } | null>(
    searchNow && _book ? { query: _book, authorName: _authors?.join(", ") } : null
  )

  const { data: result, isFetching: loading } = useBookMetadataSearch(libraryId, submitted)

  const search = () => {
    if (!book) return
    setSubmitted({ query: book, authorName: authors })
  }

  return (
    <>
      <MetadataSearchBar onSearch={search} loading={loading}>
        <div className="grow">
          <LabeledInput
            label="Author"
            defaultValue={authors}
            onValue={setAuthors}
            onEnter={search}
            preventSubmit
            hideError
          />
        </div>
        <div className="grow">
          <LabeledInput label="Book" onValue={setBook} defaultValue={book} onEnter={search} preventSubmit hideError />
        </div>
      </MetadataSearchBar>
      {show(result, loading)}
    </>
  )
}

export const BookResults: FC<{
  results: MetadataBook[] | undefined
  loading: boolean
  onSelect: (result: MetadataBook | null) => void
}> = ({ results, loading, onSelect }) => (
  <MetadataResults
    results={results}
    loading={loading}
    onSelect={onSelect}
    kind="cover"
    title={book => book.title}
    subtitle={book =>
      [book.authors?.map(author => author.name).join(", "), book.releaseDate?.slice(0, 4)].filter(Boolean).join(" - ")
    }
    image={book => book.coverURL}
  />
)
