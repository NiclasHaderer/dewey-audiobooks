import type { ListeningSession } from "./listening-session"

export interface ProgressUpdate {
  at: string
  positionMs: number
  sessions: Array<ListeningSession>
}
