import { UUID } from "@dewey/client"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { QueryView } from "@dewey/components/status-page"
import { UserForm } from "@dewey/components/user-form"
import { href } from "@dewey/hrefs"
import { useUser } from "@dewey/queries/user-queries"

export const SettingsUserOutlet = ({ userId }: { userId: UUID }) => (
  <QueryView query={useUser(userId)}>
    {user => (
      <EditPage back={href("/settings/users")}>
        <UserForm user={user} />
      </EditPage>
    )}
  </QueryView>
)
