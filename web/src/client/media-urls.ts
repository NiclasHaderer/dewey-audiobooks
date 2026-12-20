import { UUID } from "@dewey/client"
import { serverUrl } from "./server"

export const coverPath = (id: UUID) => `/api/stream/images/${id}`
export const trackPath = (id: UUID) => `/api/stream/audio/${id}`

export const coverStreamUrl = (id: UUID) => serverUrl(coverPath(id))
export const trackStreamUrl = (id: UUID) => serverUrl(trackPath(id))
