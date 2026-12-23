import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, StartJobs } from "@dewey/client"
import { queries } from "./query-definitions"

export const useFolders = (path: string) => useQuery(queries.folders(path))
export const useMetadataAgents = () => useQuery(queries.metadataAgents)
export const useFileScanners = () => useQuery(queries.fileScanners)
export const useServerVersion = () => useQuery(queries.serverVersion)
export const useServerLicenses = () => useQuery(queries.serverLicenses)
export const useWebLicenses = () => useQuery(queries.webLicenses)

export const useStartJobs = () =>
  useMutation({
    meta: { action: "start the job" },
    mutationFn: (request: StartJobs) => Api.startJobs(request),
  })
