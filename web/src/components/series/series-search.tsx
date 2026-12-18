import { FC, ReactNode, useState } from "react"
import { MetadataSeries, UUID } from "@dewey/client"
import { MetadataResults } from "@dewey/components/generic/metadata-results"
import { MetadataSearchBar } from "@dewey/components/generic/metadata-search-bar"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { useSeriesMetadataSearch } from "@dewey/queries/metadata-queries"

export const SeriesSearch: FC<{
  series?: string | null | undefined
  authors?: string[] | null | undefined
  libraryId: UUID
  searchNow?: boolean
  show: (results: MetadataSeries[] | undefined, loading: boolean) => ReactNode
}> = ({ series: _series, authors: _authors, libraryId, show, searchNow }) => {
  const [authors, setAuthors] = useState(_authors?.join(", "))
  const [series, setSeries] = useState(_series)
  const [submitted, setSubmitted] = useState<{ query: string; authorName: string | undefined } | null>(
    searchNow && _series ? { query: _series, authorName: _authors?.join(", ") } : null
  )

  const { data: result, isFetching: loading } = useSeriesMetadataSearch(libraryId, submitted)

  const search = () => {
    if (!series) return
    setSubmitted({ query: series, authorName: authors })
  }

  return (
    <>
      <MetadataSearchBar onSearch={search} loading={loading}>
        <div className="grow">
          <LabeledInput
            label="Series"
            onValue={setSeries}
            defaultValue={series}
            onEnter={search}
            preventSubmit
            hideError
          />
        </div>
        <div className="grow">
          <LabeledInput
            label="Author"
            onValue={setAuthors}
            defaultValue={authors}
            onEnter={search}
            preventSubmit
            hideError
          />
        </div>
      </MetadataSearchBar>
      {show(result, loading)}
    </>
  )
}

export const SeriesResults: FC<{
  results: MetadataSeries[] | undefined
  loading: boolean
  onSelect: (result: MetadataSeries | null) => void
}> = ({ results, loading, onSelect }) => (
  <MetadataResults
    results={results}
    loading={loading}
    onSelect={onSelect}
    kind="series"
    title={series => series.title}
    subtitle={series => series.authors?.join(", ") ?? null}
    image={series => series.coverURL}
  />
)
