import { UUID } from "@dewey/client"
import { LibraryForm } from "@dewey/components/library/library-form"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { QueryView } from "@dewey/components/status-page"
import { useLibrary } from "@dewey/queries/library-queries"

export const SettingsLibraryOutlet = ({ libraryId }: { libraryId: UUID }) => (
  <QueryView query={useLibrary(libraryId)}>
    {library => (
      <EditPage back="/settings/libraries">
        <LibraryForm library={library} />
      </EditPage>
    )}
  </QueryView>
)
