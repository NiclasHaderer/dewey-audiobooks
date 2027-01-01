import { PlusIcon } from "lucide-react"
import { useMemo } from "react"
import { useSession } from "@dewey/client"
import { PasswordForm } from "@dewey/components/account/account"
import { ConfirmPasswordDialog } from "@dewey/components/confirm-password-dialog"
import { DataTable } from "@dewey/components/data-table/data-table"
import { DataTableToolbar } from "@dewey/components/data-table/data-table-toolbar"
import { EditDialog, useEdit } from "@dewey/components/settings/settings-edit"
import { Button } from "@dewey/components/ui/button"
import { UserRow, userColumns } from "@dewey/components/user-columns"
import { UserForm } from "@dewey/components/user-form"
import { useDialog } from "@dewey/hooks/use-dialog"
import { href } from "@dewey/hrefs"
import { useDeleteUser, useUsers } from "@dewey/queries/user-queries"

const userHref = (user: UserRow | "new") =>
  user === "new" ? href("/settings/users/new") : href("/settings/users/:userId", { userId: user.id })

const passwordHref = (user: UserRow) => href("/settings/users/:userId/password", { userId: user.id })

export const UserManager = () => {
  const loggedInUserId = useSession(s => s.userId)
  const { data: users } = useUsers()
  const deleteUser = useDeleteUser()
  const deleting = useDialog<UserRow>()
  const userToDelete = deleting.item
  const edit = useEdit(userHref)
  const changingPassword = useEdit(passwordHref)

  const columns = useMemo(
    () =>
      userColumns({
        currentUserId: loggedInUserId,
        onEdit: edit.open,
        onChangePassword: changingPassword.open,
        onDelete: deleting.open,
      }),
    [loggedInUserId, edit.open, changingPassword.open, deleting.open]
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
            <DataTableToolbar table={table} searchColumnId="username" searchPlaceholder="Filter users...">
              <Button size="sm" className="h-8" aria-label="Create new user" onPress={() => edit.open("new")}>
                <PlusIcon />
                <span className="hidden sm:inline">Create new user</span>
              </Button>
            </DataTableToolbar>
          )}
        />
      </div>
      {edit.item && (
        <EditDialog key={edit.key} isOpen={edit.isOpen} onClose={edit.close}>
          <UserForm user={edit.item === "new" ? undefined : edit.item} />
        </EditDialog>
      )}
      {changingPassword.item && (
        <EditDialog key={changingPassword.key} isOpen={changingPassword.isOpen} onClose={changingPassword.close}>
          <PasswordForm user={changingPassword.item} />
        </EditDialog>
      )}
      {userToDelete && (
        <ConfirmPasswordDialog
          key={deleting.key}
          isOpen={deleting.isOpen}
          onClose={deleting.close}
          title={`Delete ${userToDelete.username}?`}
          description="This permanently deletes the account and all associated data. It cannot be undone."
          action="Delete user"
          isPending={deleteUser.isPending}
          onConfirm={password =>
            deleteUser.mutate({ id: userToDelete.id, password }, { onSuccess: () => deleting.close() })
          }
        />
      )}
    </>
  )
}
