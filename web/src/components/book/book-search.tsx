import { FC, useState } from "react"
import { MetadataBook, UUID } from "@dewey/client"
import { MetadataResults } from "@dewey/components/generic/metadata-results"
import { MetadataSearchBar } from "@dewey/components/generic/metadata-search-bar"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { useBookMetadataSearch } from "@dewey/queries/metadata-queries"

export const BookSearch: FC<{
  authors?: string[] | null | undefined
  book?: string | null | undefined
  libraryId: UUID
  onSelect: (result: MetadataBook) => void
}> = ({ book: _book, authors: _authors, libraryId, onSelect }) => {
  const [authors, setAuthors] = useState(_authors?.join(", "))
  const [book, setBook] = useState(_book)
  const [submitted, setSubmitted] = useState<{ query: string; authorName: string | undefined } | null>(null)

  const { data: result, isFetching: loading } = useBookMetadataSearch(libraryId, submitted)

  const search = () => {
    if (!book) return
    setSubmitted({ query: book, authorName: authors })
  }

  return (
    <>
      <MetadataSearchBar onSearch={search}>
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
      <MetadataResults
        results={result}
        loading={loading}
        onSelect={onSelect}
        title={book => book.title}
        description={book => book.description}
        image={book =>
          book.coverURL ? <img className="h-28 w-28" alt={book.title ?? "Cover"} src={book.coverURL} /> : null
        }
      />
    </>
  )
}
