import { UUID } from "@dewey/client"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { UserForm } from "@dewey/components/user-form"
import { useUsers } from "@dewey/queries/user-queries"

export const SettingsUserOutlet = ({ userId }: { userId: UUID }) => {
  const user = useUsers().data?.find(user => user.id === userId)
  return (
    user && (
      <EditPage back="/settings/users">
        <UserForm user={user} />
      </EditPage>
    )
  )
}
