import { TokenForm } from "@dewey/components/account/access-tokens"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsNewTokenOutlet = () => {
  const { data: user } = useCurrentUser()
  return (
    user && (
      <EditPage back="/settings/tokens">
        <TokenForm user={user} />
      </EditPage>
    )
  )
}
