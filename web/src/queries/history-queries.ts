import { useInfiniteQuery, useQuery } from "@tanstack/react-query"
import { DaySpan } from "@dewey/lib/listening-days"
import { queries } from "./query-definitions"

export const useListeningDays = () => useQuery(queries.listeningDays)

export const useListeningHistory = (day: string | undefined) => useInfiniteQuery(queries.listeningHistory(day))

export const useListenedBooks = (span: DaySpan) => useQuery(queries.listenedBooks(span))
