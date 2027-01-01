import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Api, ServerSettings, StartJobs, UpdateJobSchedule } from "@dewey/client"
import { invalidates, queries } from "./query-definitions"

export const useFolders = (path: string) => useQuery(queries.folders(path))
export const useMetadataAgents = () => useQuery(queries.metadataAgents)
export const useFileScanners = () => useQuery(queries.fileScanners)
export const useServerVersion = () => useQuery(queries.serverVersion)
export const useServerLicenses = () => useQuery(queries.serverLicenses)
export const useWebLicenses = () => useQuery(queries.webLicenses)

export const useServerSettings = () => useQuery(queries.serverSettings)

export const useUpdateServerSettings = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "save the server settings", invalidates: invalidates.serverSettings },
    mutationFn: (settings: ServerSettings) => Api.updateServerSettings(settings),
    onMutate: settings => queryClient.setQueryData(queries.serverSettings.queryKey, settings),
    onError: () => queryClient.invalidateQueries(queries.serverSettings),
  })
}

export const useJobSchedule = () => useQuery(queries.jobSchedule)

export const useJobSchedulePreview = (scanCron: string | null) =>
  useQuery({
    ...queries.jobSchedulePreview(scanCron ?? ""),
    enabled: scanCron !== null,
    placeholderData: keepPreviousData,
  })

export const useUpdateJobSchedule = () =>
  useMutation({
    meta: { action: "save the schedule", invalidates: invalidates.jobSchedule },
    mutationFn: (schedule: UpdateJobSchedule) => Api.updateJobSchedule(schedule),
  })

export const useStartJobs = () =>
  useMutation({
    meta: { action: "start the job" },
    mutationFn: (request: StartJobs) => Api.startJobs(request),
  })
