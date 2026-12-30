import { create } from "zustand"
import { persist } from "zustand/middleware"
import { persisted } from "./persisted"

const MAX_RECENT_SEARCHES = 8

interface RecentSearches {
  queries: string[]
}

export const useRecentSearches = create<RecentSearches>()(
  persist((): RecentSearches => ({ queries: [] }), persisted("recent-searches"))
)

const sameSearch = (a: string, b: string) => a.toLowerCase() === b.toLowerCase()

export const recentSearches = {
  add: (search: string) => {
    const query = search.trim()
    if (query === "") return
    useRecentSearches.setState(({ queries }) => ({
      queries: [query, ...queries.filter(other => !sameSearch(other, query))].slice(0, MAX_RECENT_SEARCHES),
    }))
  },
  clear: () => useRecentSearches.setState({ queries: [] }),
}
