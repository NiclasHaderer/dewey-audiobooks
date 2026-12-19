import { useMemo } from "react"
import { useSession } from "@dewey/client"
import { DataTable } from "@dewey/components/data-table/data-table"
import { DataTableToolbar } from "@dewey/components/data-table/data-table-toolbar"
import { EditDialog, useEdit } from "@dewey/components/settings/settings-edit"
import { UserRow, userColumns } from "@dewey/components/user-columns"
import { UserForm } from "@dewey/components/user-form"
import { href } from "@dewey/hrefs"
import { useDeleteUser, useUsers } from "@dewey/queries/user-queries"

const userHref = (user: UserRow) => href("/settings/users/:userId", { userId: user.id })

export const UserManager = () => {
  const loggedInUserId = useSession(s => s.accessToken?.payload.sub)
  const { data: users } = useUsers()
  const { mutate: deleteUser } = useDeleteUser()
  const edit = useEdit(userHref)

  const columns = useMemo(
    () => userColumns({ currentUserId: loggedInUserId, onEdit: edit.open, onDelete: user => deleteUser(user.id) }),
    [loggedInUserId, edit.open, deleteUser]
  )

  return (
    <>
      <div className="flex min-h-0 flex-1 flex-col">
        <DataTable
          columns={columns}
          data={users ?? []}
          onRowClick={edit.open}
          emptyState="No users yet"
          toolbar={table => (
            <DataTableToolbar table={table} searchColumnId="username" searchPlaceholder="Filter users..." />
          )}
        />
      </div>
      {edit.item && (
        <EditDialog key={edit.key} isOpen={edit.isOpen} onClose={edit.close}>
          <UserForm user={edit.item} />
        </EditDialog>
      )}
    </>
  )
}
