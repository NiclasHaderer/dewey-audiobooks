import { useEffect } from "react"
import { useLocation } from "wouter"
import { libraryDestinations } from "@dewey/components/menu/library-nav"
import { librariesItem } from "@dewey/components/menu/settings-nav"
import { useActiveLibraryId } from "@dewey/hooks/use-current-library"
import { useCurrentUser } from "@dewey/queries/current-user-queries"
import { useLibraries } from "@dewey/queries/library-queries"

export const LibrariesOutlet = () => {
  const { data: libraries } = useLibraries()
  const libraryId = useActiveLibraryId()
  const { data: user } = useCurrentUser()
  const [, navigate] = useLocation()

  useEffect(() => {
    if (!libraries) return
    if (libraryId) {
      navigate(libraryDestinations(libraryId)[0].href, { replace: true })
      return
    }
    // Only admins can create libraries (in settings). Regular users stay here
    // and get the contact-your-admin message below.
    if (user?.permissions.isAdmin) navigate(librariesItem.href)
  }, [libraries, libraryId, user, navigate])

  if (!libraries || libraries.length > 0) return null

  return (
    <div className="text-muted-foreground mx-4 mt-16 text-center sm:mx-10">
      <p className="text-lg font-medium">No libraries available</p>
      <p className="mt-1 text-sm">Contact your administrator to get access to a library.</p>
    </div>
  )
}
