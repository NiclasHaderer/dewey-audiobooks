import { UUID } from "@/client"
import { NameList } from "@/components/name-list.tsx"
import { href } from "@dewey/hrefs"

export const NarratorListOutlet = ({ libraryId }: { libraryId: UUID }) => {
  return (
    <NameList
      libraryId={libraryId}
      resource="narrators"
      title="Narrators"
      unit="narrator"
      itemHref={narratorName => href("/libraries/:libraryId/narrators/:narratorName", { libraryId, narratorName })}
    />
  )
}
