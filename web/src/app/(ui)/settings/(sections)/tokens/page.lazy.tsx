import { AccessTokens } from "@dewey/components/account/access-tokens"
import { SettingsSection, useSettingsUser } from "@dewey/components/settings/settings-section"

export const SettingsTokensOutlet = () => (
  <SettingsSection title="Access tokens">
    <AccessTokens user={useSettingsUser()} />
  </SettingsSection>
)
