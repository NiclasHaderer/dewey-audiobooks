import { UUID } from "@dewey/client"
import { TokenForm } from "@dewey/components/account/access-tokens"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSettingsUser } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { href } from "@dewey/hrefs"
import { useAccessToken } from "@dewey/queries/access-token-queries"

export const SettingsTokenOutlet = ({ tokenId }: { tokenId: UUID }) => {
  const user = useSettingsUser()
  return (
    <QueryView query={useAccessToken(tokenId)}>
      {token => (
        <EditPage back={href("/settings/tokens")}>
          <TokenForm user={user} token={token} />
        </EditPage>
      )}
    </QueryView>
  )
}
