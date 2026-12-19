import { LibraryForm } from "@dewey/components/library/library-form"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { href } from "@dewey/hrefs"

export const SettingsNewLibraryOutlet = () => (
  <EditPage back={href("/settings/libraries")}>
    <LibraryForm />
  </EditPage>
)
