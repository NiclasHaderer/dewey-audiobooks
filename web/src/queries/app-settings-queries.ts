import { useMutation, useQuery } from "@tanstack/react-query"
import { appSettings } from "@dewey/state/app-settings"
import { queries } from "./query-definitions"

export const useAppSettings = () => useQuery(queries.appSettings)

export const useUpdateAppSettings = () =>
  useMutation({
    meta: { action: "save your app settings", invalidates: [queries.appSettings.queryKey] },
    mutationFn: appSettings.change,
  })
