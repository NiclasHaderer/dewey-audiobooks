import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { appSettings } from "@dewey/state/app-settings"
import { queries } from "./query-definitions"

export const useAppSettings = () => useQuery(queries.appSettings)

export const useUpdateAppSettings = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "save your app settings" },
    mutationFn: appSettings.change,
    onSuccess: settings => queryClient.setQueryData(queries.appSettings.queryKey, settings),
  })
}
