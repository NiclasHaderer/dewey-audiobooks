import type { ImageSize } from "./generated/models/image-size"
import type { UUID } from "./generated/models/uuid"

export const coverPath = (id: UUID, size?: ImageSize) => `/api/stream/images/${id}${size ? `?size=${size}` : ""}`
export const trackPath = (id: UUID) => `/api/stream/audio/${id}`
