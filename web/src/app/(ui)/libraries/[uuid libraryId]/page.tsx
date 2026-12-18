import { UUID } from "@/client"
import { Redirect } from "wouter"

export const LibraryHomeOutlet = ({ libraryId }: { libraryId: UUID }) => (
  <Redirect to={`/libraries/${libraryId}/books`} replace={true} />
)
