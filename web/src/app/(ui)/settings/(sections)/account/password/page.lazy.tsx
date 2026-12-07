import { PasswordForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsAccountPasswordOutlet = () => {
  const { data: user } = useCurrentUser()
  return (
    user && (
      <EditPage back="/settings/account">
        <PasswordForm user={user} />
      </EditPage>
    )
  )
}
