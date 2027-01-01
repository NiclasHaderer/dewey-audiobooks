import { UUID } from "@dewey/client"
import { PasswordForm } from "@dewey/components/account/account"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { QueryView } from "@dewey/components/status-page"
import { href } from "@dewey/hrefs"
import { useUser } from "@dewey/queries/user-queries"

export const SettingsUserPasswordOutlet = ({ userId }: { userId: UUID }) => (
  <QueryView query={useUser(userId)}>
    {user => (
      <EditPage back={href("/settings/users")}>
        <PasswordForm user={user} />
      </EditPage>
    )}
  </QueryView>
)
