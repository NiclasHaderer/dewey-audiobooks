import { LockIcon, UserIcon } from "lucide-react"
import { FC } from "react"
import { toast } from "sonner"
import { CheckboxLine } from "@dewey/components/input/checkbox-line"
import { FieldGroup, FieldRow, WIDE_LABEL } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { OwnPassword, requirePassword } from "@dewey/components/input/own-password"
import { usePasswordToggle } from "@dewey/components/input/password-toggle"
import { LibraryAccess, LibraryGrant } from "@dewey/components/library/library-access"
import { EditBody, useEditDone } from "@dewey/components/settings/settings-edit"
import { UserRow } from "@dewey/components/user-columns"
import { Form, useForm } from "@dewey/hooks/use-form"
import { useLibraries } from "@dewey/queries/library-queries"
import { useCreateUser, useUpdateUser } from "@dewey/queries/user-queries"

type UserFormValues = {
  username: string
  password: string
  currentPassword: string
  admin: boolean
  libraries: LibraryGrant[]
}

export const UserForm: FC<{ user?: UserRow }> = ({ user }) => {
  const { data: libraries } = useLibraries()
  const createUser = useCreateUser()
  const updateUser = useUpdateUser()
  const password = usePasswordToggle()
  const done = useEditDone()
  const form = useForm<UserFormValues>(
    {
      username: user?.username ?? "",
      password: "",
      currentPassword: "",
      admin: user?.permissions.isAdmin ?? false,
      libraries: user?.permissions.libraries.map(({ id, permissions }) => ({ id, permissions })) ?? [],
    },
    {
      keepWhitespace: ["password", "currentPassword"],
      validate: {
        username: (username: string) => username.length >= 3 || "Username must be at least 3 characters",
        password: (password: string) =>
          user !== undefined || password.length >= 6 || "Password must be at least 6 characters",
        currentPassword: requirePassword,
      },
    }
  )

  const submit = ({ username, password, currentPassword, admin, libraries }: UserFormValues) => {
    const permissions = { isAdmin: admin, libraries }
    const finish = (message: string) => ({
      onSuccess: () => {
        toast.success(message)
        done()
      },
    })
    if (user) updateUser.mutate({ id: user.id, username, currentPassword, permissions }, finish("User updated"))
    else createUser.mutate({ username, password, currentPassword, permissions }, finish("User created"))
  }

  return (
    <Form form={form} onSubmit={submit}>
      <EditBody
        title={user ? "Edit user" : "Create user"}
        submit={{ label: user ? "Save" : "Create", isPending: updateUser.isPending || createUser.isPending }}
      >
        <FieldGroup>
          <ManagedInput
            name="username"
            label="Name"
            labelClassName={WIDE_LABEL}
            placeholder="Name"
            leftIcon={<UserIcon />}
            autoComplete="off"
          />
          {user ? null : (
            <ManagedInput
              name="password"
              label="Password"
              labelClassName={WIDE_LABEL}
              type={password.type}
              placeholder="At least 6 characters"
              leftIcon={<LockIcon />}
              rightIcon={password.toggle}
              autoComplete="new-password"
            />
          )}
          <CheckboxLine name="admin" label="Admin rights" labelClassName={WIDE_LABEL} />
          <FieldRow label="Libraries" compound labelClassName={WIDE_LABEL}>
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
          <OwnPassword name="currentPassword" />
        </FieldGroup>
      </EditBody>
    </Form>
  )
}
