import { CommandIcon } from "lucide-react"
import { FC, KeyboardEvent, ReactNode, useRef, useState } from "react"
import { SearchInput } from "@dewey/components/input/search-input"
import { RecentSearches } from "@dewey/components/menu/recent-searches"
import { SearchResults } from "@dewey/components/menu/search-results"
import { useCloseOnBack } from "@dewey/hooks/use-close-on-back"
import { useLibrarySearch } from "@dewey/queries/library-search-query"
import { useRecentSearches } from "@dewey/state/recent-searches"
import { useEvent } from "../../hooks/use-event"
import { useFocusTrap } from "../../hooks/use-focus-trap"

const KeyCap: FC<{ children: ReactNode }> = ({ children }) => (
  <kbd className="border-border/60 text-muted-foreground/80 flex h-5 min-w-5 items-center justify-center rounded-md border px-1 text-[0.7rem] font-medium shadow-xs">
    {children}
  </kbd>
)

export const LibrarySearch: FC = () => {
  const { query, setQuery, result } = useLibrarySearch()
  const [resultVisible, setResultVisible] = useState(false)
  const [prevQuery, setPrevQuery] = useState("")
  const [searchOverlay, setSearchOverlay] = useState<HTMLDivElement | null>(null)
  const inputElement = useRef<HTMLInputElement | null>(null)
  const hasRecentSearches = useRecentSearches(state => state.queries.length > 0)
  const blank = query.trim() === ""
  const panelOpen = resultVisible && (blank ? hasRecentSearches : result !== null)
  useCloseOnBack(panelOpen, () => setResultVisible(false))
  const { focusPrevious, focusNext } = useFocusTrap(searchOverlay, () => blank || !resultVisible)

  useEvent(window, "keyup", event => {
    if (event.key === "Escape") setResultVisible(false)
  })

  useEvent(window, "keydown", event => {
    if (event.key.toLowerCase() !== "k" || !(event.metaKey || event.ctrlKey)) return
    event.preventDefault()
    inputElement.current?.focus()
    inputElement.current?.select()
  })

  // Picking or clearing a recent search removes the clicked button before the click gets here, so `contains` would take
  // it for a click outside. The path still has the elements from when the click happened.
  useEvent(window, "click", event => {
    if (searchOverlay && !event.composedPath().includes(searchOverlay)) setResultVisible(false)
  })

  const modifyFocus = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === "ArrowUp") {
      event.preventDefault()
      focusPrevious()
    } else if (event.key === "ArrowDown") {
      event.preventDefault()
      focusNext()
    }
  }

  if (query !== prevQuery) {
    setPrevQuery(query)
    setResultVisible(true)
  }

  const selectRecent = (recent: string) => {
    setQuery(recent)
    inputElement.current?.focus()
  }

  return (
    <div
      className="relative mx-auto w-full max-w-xl px-3 shadow-none"
      onKeyDown={modifyFocus}
      onBlur={event => {
        if (event.relatedTarget && !event.currentTarget.contains(event.relatedTarget)) setResultVisible(false)
      }}
      ref={setSearchOverlay}
    >
      <SearchInput
        groupClassName="py-1"
        rightIcon={
          <span className="mr-1.5 flex items-center gap-1 transition-opacity duration-150 group-focus-within:opacity-0">
            <KeyCap>
              <CommandIcon className="size-3" />
            </KeyCap>
            <KeyCap>K</KeyCap>
          </span>
        }
        ref={inputElement}
        value={query}
        onChange={event => setQuery(event.target.value)}
        onFocus={() => setResultVisible(true)}
        onClick={() => setResultVisible(true)}
      />
      {panelOpen ? (
        <div className="bg-popover border-border/60 absolute inset-x-3 top-full z-10 mt-2 max-h-[min(70dvh,40rem)] overflow-y-auto rounded-xl border p-2 shadow-2xl shadow-black/20">
          {blank ? (
            <RecentSearches onSelect={selectRecent} />
          ) : result ? (
            <SearchResults search={result} query={query} onClose={() => setResultVisible(false)} />
          ) : null}
        </div>
      ) : null}
    </div>
  )
}
