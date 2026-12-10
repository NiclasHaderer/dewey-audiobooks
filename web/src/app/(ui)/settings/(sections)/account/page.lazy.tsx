import { useEffect } from "react"
import { useSession } from "@dewey/client"
import { User } from "@dewey/components/account/account"
import { SettingsSection, useSettingsUser } from "@dewey/components/settings/settings-section"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsAccountOutlet = () => {
  const user = useSettingsUser()
  const { refetch } = useCurrentUser()
  const jwt = useSession(s => s.accessTokenStr)
  useEffect(() => void refetch(), [jwt, refetch])
  return (
    <SettingsSection title="Account">
      <div className="flex flex-col gap-4">
        <User user={user} />
      </div>
    </SettingsSection>
  )
}
