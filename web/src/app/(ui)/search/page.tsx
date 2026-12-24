import { useState } from "react"
import { useLocation, useSearch } from "wouter"
import { SearchInput } from "@dewey/components/input/search-input"
import { MobileTopBar } from "@dewey/components/menu/mobile-top-bar"
import { RecentSearches } from "@dewey/components/menu/recent-searches"
import { SearchResults } from "@dewey/components/menu/search-results"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { useLibrarySearch } from "@dewey/queries/library-search-query"
import { useRecentSearches } from "@dewey/state/recent-searches"

export const SearchOutlet = () => {
  const [pathname, navigate] = useLocation()
  const search = useSearch()
  // Kept in the address, so the results are still there after going back from one of them.
  const [initialQuery] = useState(() => new URLSearchParams(search).get("q") ?? "")
  const { query, setQuery, result } = useLibrarySearch(150, initialQuery)
  const hasRecentSearches = useRecentSearches(state => state.queries.length > 0)
  const searchFor = (value: string) => {
    setQuery(value)
    navigate(value ? `${pathname}?${new URLSearchParams({ q: value })}` : pathname, { replace: true })
  }
  usePageTitle("Search")

  return (
    <div className="mx-auto flex min-h-0 w-full max-w-3xl flex-col px-5 pb-4">
      <MobileTopBar logo={false}>
        <div className="min-w-0 grow">
          <SearchInput
            groupClassName="py-2"
            autoFocus={initialQuery === ""}
            data-search-input
            value={query}
            onChange={event => searchFor(event.target.value)}
          />
        </div>
      </MobileTopBar>

      {query.trim() !== "" ? (
        result ? (
          <SearchResults search={result} query={query} onClose={() => {}} />
        ) : null
      ) : hasRecentSearches ? (
        <RecentSearches onSelect={searchFor} />
      ) : (
        <p className="text-muted-foreground mt-16 text-center text-sm">Search books, series and authors.</p>
      )}
    </div>
  )
}
