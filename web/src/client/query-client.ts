import { MutationCache, onlineManager, QueryCache, QueryClient, QueryKey } from "@tanstack/react-query"
import { toast } from "sonner"
import { isOnline, subscribeOnline } from "@dewey/hooks/online-status"
import { isAuthError, isNetworkError, isNotFoundError } from "./api-error"

declare module "@tanstack/react-query" {
  interface Register {
    queryMeta: { action: string }
    mutationMeta: { action: string; invalidates?: readonly QueryKey[] }
  }
}

const report = (error: Error, action: string | undefined) => {
  if (isAuthError(error)) {
    const expired = "Your session expired. Please log in again."
    toast.error(expired, { id: expired })
    return
  }
  const headline = action ? `Could not ${action}` : "Something went wrong"
  const detail = isNetworkError(error)
    ? ", you are offline"
    : error.message && error.message !== headline
      ? `: ${error.message}`
      : ""
  toast.error(`${headline}${detail}`, { id: error.message || headline })
}

onlineManager.setEventListener(setOnline => {
  setOnline(isOnline())
  return subscribeOnline(() => setOnline(isOnline()))
})

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError: (error, query) => {
      if (isNetworkError(error) || isNotFoundError(error)) return
      report(error, query.meta?.action)
    },
  }),
  mutationCache: new MutationCache({
    onError: (error, _variables, _context, mutation) => report(error, mutation.meta?.action),
    onSuccess: (_data, _variables, _context, mutation) => invalidate(mutation.meta?.invalidates ?? []),
  }),
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: false,
      refetchOnWindowFocus: false,
      // An answer given offline is fresh but incomplete, so it must not wait for staleness once the server is back.
      refetchOnReconnect: "always",
      networkMode: "offlineFirst",
    },
    mutations: {
      networkMode: "offlineFirst",
    },
  },
})

export const invalidate = async (keys: readonly QueryKey[]): Promise<void> => {
  await Promise.all(keys.map(queryKey => queryClient.invalidateQueries({ queryKey })))
}
