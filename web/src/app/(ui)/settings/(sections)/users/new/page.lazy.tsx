import { EditPage } from "@dewey/components/settings/settings-edit"
import { UserForm } from "@dewey/components/user-form"
import { href } from "@dewey/hrefs"

export const SettingsNewUserOutlet = () => (
  <EditPage back={href("/settings/users")}>
    <UserForm />
  </EditPage>
)
