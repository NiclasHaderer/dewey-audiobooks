import { useInfiniteQuery, useQuery } from "@tanstack/react-query"
import { queries } from "./query-definitions"

export const useListeningDays = () => useQuery(queries.listeningDays)

export const useListeningHistory = (day: string | undefined) => useInfiniteQuery(queries.listeningHistory(day))
