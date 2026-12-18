import { UUID } from "@dewey/client"
import { mediaUrl } from "./server"

export const coverPath = (id: UUID) => `/api/stream/images/${id}`
export const trackPath = (id: UUID) => `/api/stream/audio/${id}`

export const coverStreamUrl = (id: UUID) => mediaUrl(coverPath(id))
export const trackStreamUrl = (id: UUID) => mediaUrl(trackPath(id))
