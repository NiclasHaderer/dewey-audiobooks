import { UserIcon } from "lucide-react"
import { FC } from "react"
import { toast } from "sonner"
import { CheckboxLine } from "@dewey/components/input/checkbox-line"
import { FieldGroup, FieldRow } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { LibraryAccess, LibraryGrant } from "@dewey/components/library/library-access"
import { EditBody, useEditDone } from "@dewey/components/settings/settings-edit"
import { UserRow } from "@dewey/components/user-columns"
import { Form, useForm } from "@dewey/hooks/use-form"
import { useLibraries } from "@dewey/queries/library-queries"
import { useUpdateUser } from "@dewey/queries/user-queries"

type UserFormValues = { username: string; admin: boolean; libraries: LibraryGrant[] }

export const UserForm: FC<{ user: UserRow }> = ({ user }) => {
  const { data: libraries } = useLibraries()
  const updateUser = useUpdateUser()
  const done = useEditDone()
  const form = useForm<UserFormValues>(
    {
      username: user.username,
      admin: user.permissions.isAdmin,
      libraries: user.permissions.libraries.map(({ id, permissions }) => ({ id, permissions })),
    },
    { validate: { username: (username: string) => username.length >= 3 || "Username must be at least 3 characters" } }
  )

  const submit = ({ username, admin, libraries }: UserFormValues) =>
    updateUser.mutate(
      { id: user.id, username, permissions: { isAdmin: admin, libraries } },
      {
        onSuccess: () => {
          toast.success("User updated")
          done()
        },
      }
    )

  return (
    <Form form={form} onSubmit={submit}>
      <EditBody title="Edit user" submit={{ isPending: updateUser.isPending }}>
        <FieldGroup>
          <ManagedInput name="username" label="Name" labelClassName="w-28" placeholder="Name" leftIcon={<UserIcon />} />
          <CheckboxLine name="admin" label="Admin rights" labelClassName="w-28" />
          <FieldRow label="Libraries" compound labelClassName="w-28">
            {form.fields.admin ? (
              <p className="text-muted-foreground text-sm leading-8">Admins can read and write every library.</p>
            ) : (
              <LibraryAccess
                libraries={libraries ?? []}
                value={form.fields.libraries}
                onChange={grants => form.setFields({ libraries: grants })}
              />
            )}
          </FieldRow>
        </FieldGroup>
      </EditBody>
    </Form>
  )
}
