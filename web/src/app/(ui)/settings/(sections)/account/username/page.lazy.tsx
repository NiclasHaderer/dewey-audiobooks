import { UsernameForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"
import { href } from "@dewey/hrefs"

export const SettingsAccountUsernameOutlet = () => (
  <EditPage back={href("/settings/account")}>
    <UsernameForm user={useSettingsUser()} />
  </EditPage>
)
