import { UUID } from "@/client"
import { NameList } from "@/components/name-list.tsx"
import { href } from "@dewey/hrefs"

export const GenreListOutlet = ({ libraryId }: { libraryId: UUID }) => {
  return (
    <NameList
      libraryId={libraryId}
      resource="genres"
      title="Genres"
      unit="genre"
      itemHref={genreName => href("/libraries/:libraryId/genres/:genreName", { libraryId, genreName })}
    />
  )
}
