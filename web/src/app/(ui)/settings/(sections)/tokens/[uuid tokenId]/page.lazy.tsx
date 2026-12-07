import { UUID } from "@dewey/client"
import { TokenForm } from "@dewey/components/account/access-tokens"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useAccessTokens } from "@dewey/queries/access-token-queries"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsTokenOutlet = ({ tokenId }: { tokenId: UUID }) => {
  const { data: user } = useCurrentUser()
  const token = useAccessTokens().data?.find(token => token.id === tokenId)
  return (
    user &&
    token && (
      <EditPage back="/settings/tokens">
        <TokenForm user={user} token={token} />
      </EditPage>
    )
  )
}
