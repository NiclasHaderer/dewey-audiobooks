import type { MetadataRegion } from "./metadata-region"

export interface MetadataAgentApiModel {
  label: string
  name: string
  supportedRegions: Array<MetadataRegion>
}
