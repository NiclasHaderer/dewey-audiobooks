import { cn } from "cn"
import { HistoryIcon } from "lucide-react"
import { FC } from "react"
import { detailLabel } from "@dewey/components/detail/detail-layout"
import { recentSearches, useRecentSearches } from "@dewey/state/recent-searches"

export const RecentSearches: FC<{ onSelect: (query: string) => void }> = ({ onSelect }) => {
  const queries = useRecentSearches(state => state.queries)

  return (
    <section className="flex flex-col">
      <div className="flex items-baseline justify-between px-2 pt-3 pb-1.5">
        <h2 className={detailLabel}>Recent searches</h2>
        <button
          type="button"
          onClick={recentSearches.clear}
          className="text-muted-foreground no-touch:hover:text-foreground focus-visible:text-foreground cursor-pointer text-xs outline-none focus-visible:underline"
        >
          Clear
        </button>
      </div>
      {queries.map(query => (
        <button
          key={query}
          type="button"
          onClick={() => onSelect(query)}
          className={cn(
            "no-touch:hover:bg-foreground/5 focus-visible:bg-foreground/5 active:bg-foreground/5",
            "flex cursor-pointer items-center gap-3 rounded-lg px-2 py-2.5 text-left text-sm outline-none"
          )}
        >
          <HistoryIcon className="text-muted-foreground size-4 shrink-0" />
          <span className="truncate">{query}</span>
        </button>
      ))}
    </section>
  )
}
