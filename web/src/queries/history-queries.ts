import { useInfiniteQuery, useQuery } from "@tanstack/react-query"
import { DaySpan } from "@dewey/lib/listening-days"
import { queries } from "./query-definitions"

export const useListeningDays = () => useQuery(queries.listeningDays)

export const useListeningHistory = (span: DaySpan) => useInfiniteQuery(queries.listeningHistory(span))

export const useListenedBooks = (span: DaySpan) => useQuery(queries.listenedBooks(span))
