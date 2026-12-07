import { UsernameForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsAccountUsernameOutlet = () => {
  const { data: user } = useCurrentUser()
  return (
    user && (
      <EditPage back="/settings/account">
        <UsernameForm user={user} />
      </EditPage>
    )
  )
}
