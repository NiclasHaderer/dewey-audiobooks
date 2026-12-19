import { UUID } from "@/client"
import { Redirect } from "wouter"
import { sectionHref } from "@dewey/components/menu/library-nav"

export const LibraryHomeOutlet = ({ libraryId }: { libraryId: UUID }) => (
  <Redirect to={sectionHref(libraryId)} replace={true} />
)
