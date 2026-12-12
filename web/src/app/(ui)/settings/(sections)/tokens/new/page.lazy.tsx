import { TokenForm } from "@dewey/components/account/access-tokens"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"

export const SettingsNewTokenOutlet = () => (
  <EditPage back="/settings/tokens">
    <TokenForm user={useSettingsUser()} />
  </EditPage>
)
