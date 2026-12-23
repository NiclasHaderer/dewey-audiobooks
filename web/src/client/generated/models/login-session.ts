import type { UUID } from "./uuid"

export interface LoginSession {
  createdAt: string
  id: UUID
  lastUsedAt: string
  userAgent: string | null
}
