import { useQuery } from "@tanstack/react-query"
import { queries } from "./query-definitions"

export const useCurrentUser = () => useQuery(queries.currentUser)
