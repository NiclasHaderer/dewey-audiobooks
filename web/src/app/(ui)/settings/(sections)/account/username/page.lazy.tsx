import { UsernameForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"

export const SettingsAccountUsernameOutlet = () => (
  <EditPage back="/settings/account">
    <UsernameForm user={useSettingsUser()} />
  </EditPage>
)
