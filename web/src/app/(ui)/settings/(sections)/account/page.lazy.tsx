import { User } from "@dewey/components/account/account"
import { SettingsSection, useSettingsUser } from "@dewey/components/settings/settings-section"

export const SettingsAccountOutlet = () => {
  const user = useSettingsUser()
  return (
    <SettingsSection title="Account">
      <div className="flex flex-col gap-4">
        <User user={user} />
      </div>
    </SettingsSection>
  )
}
