import { useRoute } from "wouter"
import { UUID } from "@dewey/client"
import { isLibrarySection, sectionHref } from "@dewey/components/menu/library-nav"
import { isUuid } from "@dewey/hrefs"
import { useLibraries } from "@dewey/queries/library-queries"
import { useLastLibrary } from "@dewey/state/last-library"

const useLibraryRoute = () => {
  const params = useRoute<{ libraryId: string; section?: string }>("/libraries/:libraryId/:section?/*?")[1]
  return params && isUuid(params.libraryId) ? { libraryId: params.libraryId, section: params.section } : undefined
}

export const useActiveLibraryId = (): UUID | undefined => {
  const currentLibraryId = useLibraryRoute()?.libraryId
  const lastLibraryId = useLastLibrary(state => state.lastLibraryId)
  const libraries = useLibraries().data
  if (!libraries) return currentLibraryId ?? lastLibraryId
  const exists = (id: UUID | undefined) => libraries.some(library => library.id === id)
  return [currentLibraryId, lastLibraryId].find(exists) ?? libraries[0]?.id
}

// Switching keeps the section, but not the book or author open in it, which belongs to the old library. Outside a
// library there is nothing to switch, so the pickers only remember the choice.
export const useSwitchLibraryHref = () => {
  const route = useLibraryRoute()
  return (libraryId: UUID) =>
    route ? sectionHref(libraryId, isLibrarySection(route.section) ? route.section : undefined) : undefined
}
