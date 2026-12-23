import type { UUID } from "@dewey/client/generated/models"

interface JwtPayload {
  sub: UUID
  /** The id of the session */
  tid: UUID
}

export const decodeJWT = (jwt: string): JwtPayload => JSON.parse(atob(jwt.split(".")[1])) as JwtPayload
