import { useEffect } from "react"
import { useLocation, useSearch } from "wouter"
import { UUID } from "@dewey/client"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { entityHref, EntityType } from "@dewey/lib/entity-href"

export const useEntityPage = (type: EntityType, libraryId: UUID, id: UUID, title: string | undefined) => {
  const [pathname, navigate] = useLocation()
  const search = useSearch()
  usePageTitle(title)

  useEffect(() => {
    if (title === undefined) return
    const canonical = entityHref(type, libraryId, id, title)
    if (pathname !== canonical) navigate(search ? `${canonical}?${search}` : canonical, { replace: true })
  }, [type, libraryId, id, title, pathname, search, navigate])
}
