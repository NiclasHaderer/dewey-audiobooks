import { ImageSize, UUID } from "@dewey/client"
import { coverPath } from "./media-paths"
import { serverUrl } from "./server"

export const coverStreamUrl = (id: UUID, size?: ImageSize) => serverUrl(coverPath(id, size))
