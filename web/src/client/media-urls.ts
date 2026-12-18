import { UUID } from "@dewey/client"
import { mediaUrl } from "./server"

export const coverStreamUrl = (id: UUID) => mediaUrl(`/api/stream/images/${id}`)
export const trackStreamUrl = (id: UUID) => mediaUrl(`/api/stream/audio/${id}`)
