import { LibraryForm } from "@dewey/components/library/library-form"
import { EditPage } from "@dewey/components/settings/settings-edit"

export const SettingsNewLibraryOutlet = () => (
  <EditPage back="/settings/libraries">
    <LibraryForm />
  </EditPage>
)
