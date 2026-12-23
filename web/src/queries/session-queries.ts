import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, UUID } from "@dewey/client"
import { invalidates, queries } from "./query-definitions"

export const useSessions = () => useQuery(queries.sessions)

export const useEndSession = () =>
  useMutation({
    meta: { action: "log the device out", invalidates: invalidates.sessions },
    mutationFn: (id: UUID) => Api.endSession({ id }),
  })
