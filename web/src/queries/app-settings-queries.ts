import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { appSettings } from "@dewey/state/app-settings"
import { invalidates, queries } from "./query-definitions"

export const useAppSettings = () => useQuery(queries.appSettings)

export const useUpdateAppSettings = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "save your app settings", invalidates: invalidates.continueListening },
    mutationFn: appSettings.change,
    onMutate: update =>
      queryClient.setQueryData(queries.appSettings.queryKey, settings => settings && { ...settings, ...update }),
    onError: () => queryClient.invalidateQueries(queries.appSettings),
    onSuccess: settings => queryClient.setQueryData(queries.appSettings.queryKey, settings),
  })
}
