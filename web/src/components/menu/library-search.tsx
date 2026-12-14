import { CommandIcon } from "lucide-react"
import { FC, KeyboardEvent, ReactNode, useRef, useState } from "react"
import { SearchInput } from "@dewey/components/input/search-input"
import { SearchResults } from "@dewey/components/menu/search-results"
import { useLibrarySearch } from "@dewey/queries/library-search-query"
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
  const { focusPrevious, focusNext } = useFocusTrap(searchOverlay, () => !resultVisible)

  useEvent(window, "keyup", event => {
    if (event.key === "Escape") setResultVisible(false)
  })

  useEvent(window, "keydown", event => {
    if (event.key.toLowerCase() !== "k" || !(event.metaKey || event.ctrlKey)) return
    event.preventDefault()
    inputElement.current?.focus()
    inputElement.current?.select()
  })

  useEvent(window, "click", event => {
    if (!searchOverlay?.contains(event.target as HTMLElement) && inputElement.current !== event.target) {
      setResultVisible(false)
    }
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
    setResultVisible(query !== "")
  }

  return (
    <div className="relative mx-auto w-full max-w-xl px-3 shadow-none" onKeyDown={modifyFocus} ref={setSearchOverlay}>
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
        onKeyUp={event => setQuery((event.target as HTMLInputElement).value)}
        onFocus={event => {
          if (event.target.value.trim() !== "") {
            setResultVisible(true)
          }
        }}
        onClick={event => {
          if ((event.target as HTMLInputElement).value.trim() !== "") {
            setResultVisible(true)
          }
        }}
      />
      {result && resultVisible ? (
        <div className="bg-popover border-border/60 absolute inset-x-3 top-full z-10 mt-2 max-h-[min(70dvh,40rem)] overflow-y-auto rounded-xl border p-2 shadow-2xl shadow-black/20">
          <SearchResults search={result} query={query} onClose={() => setResultVisible(false)} />
        </div>
      ) : null}
    </div>
  )
}
