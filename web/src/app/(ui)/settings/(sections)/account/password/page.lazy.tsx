import { PasswordForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"
import { href } from "@dewey/hrefs"

export const SettingsAccountPasswordOutlet = () => (
  <EditPage back={href("/settings/account")}>
    <PasswordForm user={useSettingsUser()} />
  </EditPage>
)
