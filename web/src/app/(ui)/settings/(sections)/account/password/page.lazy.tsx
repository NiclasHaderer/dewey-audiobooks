import { PasswordForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"

export const SettingsAccountPasswordOutlet = () => (
  <EditPage back="/settings/account">
    <PasswordForm user={useSettingsUser()} />
  </EditPage>
)
