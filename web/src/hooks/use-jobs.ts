import { useState } from "react"
import { Api, JobSummary } from "@dewey/client"
import { useSocket } from "@dewey/hooks/use-socket"

export type JobsState = { connected: boolean; jobs: JobSummary[] }

// Each connection starts with every job the server still knows, so that first message replaces what came before
export const useJobs = (): JobsState => {
  const [jobs, setJobs] = useState<JobSummary[]>([])
  const connected = useSocket(Api.watchJobs, ({ changed, removed }, first) =>
    setJobs(current => {
      const byId = new Map(first ? [] : current.map(job => [job.progress.jobId, job]))
      for (const job of changed) byId.set(job.progress.jobId, job)
      for (const id of removed) byId.delete(id)
      return [...byId.values()]
    })
  )
  return { connected, jobs }
}
