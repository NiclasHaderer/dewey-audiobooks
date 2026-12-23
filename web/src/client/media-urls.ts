import { UUID } from "@dewey/client"
import { coverPath, trackPath } from "./media-paths"
import { serverUrl } from "./server"

export const coverStreamUrl = (id: UUID) => serverUrl(coverPath(id))
export const trackStreamUrl = (id: UUID) => serverUrl(trackPath(id))
