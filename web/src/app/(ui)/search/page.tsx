import { SearchInput } from "@dewey/components/input/search-input"
import { MobileTopBar } from "@dewey/components/menu/mobile-top-bar"
import { SearchResults } from "@dewey/components/menu/search-results"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { useLibrarySearch } from "@dewey/queries/library-search-query"

// TODO: add recent searches
export const SearchOutlet = () => {
  const { query, setQuery, result } = useLibrarySearch(150)
  usePageTitle("Search")

  return (
    <div className="mx-auto flex min-h-0 w-full max-w-3xl flex-col px-5 pb-4">
      <MobileTopBar className="bg-background/75" logo={false}>
        <div className="min-w-0 grow">
          <SearchInput
            groupClassName="py-2"
            autoFocus
            data-search-input
            value={query}
            onChange={event => setQuery(event.target.value)}
          />
        </div>
      </MobileTopBar>

      {query.trim() !== "" ? (
        result ? (
          <SearchResults search={result} query={query} onClose={() => {}} />
        ) : null
      ) : (
        <p className="text-muted-foreground mt-16 text-center text-sm">Search books, series and authors.</p>
      )}
    </div>
  )
}
