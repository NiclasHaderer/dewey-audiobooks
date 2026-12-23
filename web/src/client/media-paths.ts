import type { UUID } from "./generated/models/uuid"

// The service worker imports this file, so it can't import anything that needs a window, such as server.ts.
export const coverPath = (id: UUID | "*") => `/api/stream/images/${id}`
export const trackPath = (id: UUID) => `/api/stream/audio/${id}`
