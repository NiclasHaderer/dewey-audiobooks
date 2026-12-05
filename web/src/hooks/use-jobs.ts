import { useEffect, useState } from "react"
import { Api, JobSummary } from "@dewey/client"

const RECONNECT_MS = 2000

export type JobsState = { connected: boolean; jobs: JobSummary[] }

// Each connection starts with every job the server still knows, so that first message replaces what came before
export const useJobs = (): JobsState => {
  const [state, setState] = useState<JobsState>({ connected: false, jobs: [] })

  useEffect(() => {
    let unmounted = false
    let close = () => {}
    let retry: ReturnType<typeof setTimeout> | undefined

    const reconnect = () => {
      setState(current => ({ ...current, connected: false }))
      if (!unmounted) retry = setTimeout(() => void connect(), RECONNECT_MS)
    }

    const connect = async () => {
      const socket = await Api.watchJobs().catch(() => undefined)
      if (!socket) return reconnect()
      if (unmounted) return socket.close()
      close = () => socket.close()

      let first = true
      socket.onMessage(({ changed, removed }) => {
        const replace = first
        first = false
        setState(current => {
          const byId = new Map(replace ? [] : current.jobs.map(job => [job.progress.jobId, job]))
          for (const job of changed) byId.set(job.progress.jobId, job)
          for (const id of removed) byId.delete(id)
          return { connected: true, jobs: [...byId.values()] }
        })
      })
      socket.socket.addEventListener("close", reconnect)
    }

    void connect()
    return () => {
      unmounted = true
      clearTimeout(retry)
      close()
    }
  }, [])

  return state
}
