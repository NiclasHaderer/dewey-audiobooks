import type { FileScannerApiModel } from "./file-scanner-api-model"
import type { MetadataAgentApiModel } from "./metadata-agent-api-model"
import type { MetadataLanguage } from "./metadata-language"
import type { MetadataRegion } from "./metadata-region"
import type { UUID } from "./uuid"

export interface Library {
  bookCount: number
  combineFileScannerFields: boolean
  combineMetadataAgentFields: boolean
  fileScanners: Array<FileScannerApiModel>
  folders: Array<string>
  icon: string | null
  id: UUID
  language: MetadataLanguage
  metadataAgents: Array<MetadataAgentApiModel>
  name: string
  preferEmbeddedMetadata: boolean
  region: MetadataRegion
}
