import type { UUID } from "./uuid"

export interface ListeningSession {
  endPositionMs: number
  endedAt: string
  id: UUID
  listenedMs: number
  startPositionMs: number
  startedAt: string
}
