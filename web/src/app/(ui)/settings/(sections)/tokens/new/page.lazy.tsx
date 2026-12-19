import { TokenForm } from "@dewey/components/account/access-tokens"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"
import { href } from "@dewey/hrefs"

export const SettingsNewTokenOutlet = () => (
  <EditPage back={href("/settings/tokens")}>
    <TokenForm user={useSettingsUser()} />
  </EditPage>
)
