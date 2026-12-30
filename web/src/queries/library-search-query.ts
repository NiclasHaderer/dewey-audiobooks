import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useEffect, useState } from "react"
import { queries } from "./query-definitions"

export const useLibrarySearch = (debounceMs = 100, initialQuery = "") => {
  const [query, setQuery] = useState(initialQuery)
  const [debounced, setDebounced] = useState(initialQuery)

  useEffect(() => {
    const timeout = setTimeout(() => setDebounced(query), debounceMs)
    return () => clearTimeout(timeout)
  }, [query, debounceMs])

  const { data } = useQuery({
    ...queries.librarySearch(debounced),
    enabled: debounced.trim() !== "",
    placeholderData: keepPreviousData,
  })

  return { query, setQuery, result: data ?? null }
}
