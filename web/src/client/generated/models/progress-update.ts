import type { ListeningSession } from "./listening-session"

export interface ProgressUpdate {
  at: string | null
  positionMs: number
  sessions: Array<ListeningSession>
}
