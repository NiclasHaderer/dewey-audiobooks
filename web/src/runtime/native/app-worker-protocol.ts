import { persistKey } from "@dewey/client/persistence"

export const APP_WORKER_PARAM = "app"

export const COVER_CACHE = persistKey("covers")

export const AUTHORIZATION_REQUEST = "authorization"

export interface ServerAuthorization {
  origin: string
  header: string
}

export const AUTHORIZATION_CHANGED = "authorization-changed"
