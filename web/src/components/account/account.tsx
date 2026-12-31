import { cn } from "cn"
import { EyeIcon, IdCardIcon, LibraryIcon, LockIcon, PencilIcon, ShieldCheckIcon, Trash2Icon } from "lucide-react"
import { FC, useEffect, useRef } from "react"
import { toast } from "sonner"
import { DeweyUserWithPermissions, UserPermissions, useSession } from "@dewey/client"
import { Sessions } from "@dewey/components/account/sessions"
import { ConfirmPasswordDialog } from "@dewey/components/confirm-password-dialog"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import { CheckboxLine } from "@dewey/components/input/checkbox-line"
import { FieldGroup, WIDE_LABEL } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { requirePassword } from "@dewey/components/input/own-password"
import { usePasswordToggle } from "@dewey/components/input/password-toggle"
import { Link } from "@dewey/components/link.tsx"
import {
  EditBody,
  EditRow,
  SettingsGroup,
  settingsRowPadding,
  useEditDone,
} from "@dewey/components/settings/settings-edit"
import { Avatar, AvatarFallback } from "@dewey/components/ui/avatar"
import { Badge } from "@dewey/components/ui/badge"
import { Button } from "@dewey/components/ui/button"
import { useDialog } from "@dewey/hooks/use-dialog"
import { Form, useForm } from "@dewey/hooks/use-form.tsx"
import { href } from "@dewey/hrefs"
import { useDeleteUser, useUpdatePassword, useUpdateUsername } from "@dewey/queries/user-queries"
import { logout } from "@dewey/state/user-data"

type User = DeweyUserWithPermissions<UserPermissions>

export const User: FC<{ user: User }> = ({ user }) => {
  const deleting = useDialog<User>()
  const deleteAccount = useOnlineOnly(() => deleting.open(user))
  const isAdmin = user.permissions.isAdmin

  return (
    <div className="mx-auto flex w-full max-w-3xl flex-col gap-8">
      <div className="flex items-center gap-4 max-md:flex-col max-md:gap-3 max-md:pt-2">
        <Avatar size="lg" className="size-14 max-md:size-20">
          <AvatarFallback className="text-lg font-medium max-md:text-2xl">
            {user.username.charAt(0).toUpperCase()}
          </AvatarFallback>
        </Avatar>
        <div className="flex max-w-full min-w-0 items-center gap-2 max-md:flex-col">
          <span className="max-w-full truncate text-lg font-semibold max-md:text-xl">{user.username}</span>
          {isAdmin && (
            <Badge variant="secondary">
              <ShieldCheckIcon />
              Admin
            </Badge>
          )}
        </div>
      </div>

      <SettingsGroup title="Sign-in">
        <EditRow label="Username" href={href("/settings/account/username")} Icon={IdCardIcon} value={user.username}>
          <UsernameForm user={user} />
        </EditRow>
        <EditRow label="Password" href={href("/settings/account/password")} Icon={LockIcon} value="Change">
          <PasswordForm user={user} />
        </EditRow>
      </SettingsGroup>

      <SettingsGroup title="Library access">
        {user.permissions.libraries.length === 0 ? (
          <li className={cn("text-muted-foreground py-4 text-sm", settingsRowPadding)}>
            {isAdmin ? (
              <>
                There are no libraries yet.{" "}
                <Link href={href("/settings/libraries")} className="text-foreground underline">
                  Create one under Libraries
                </Link>
                .
              </>
            ) : (
              "You don't have access to any library yet. Ask an admin."
            )}
          </li>
        ) : (
          user.permissions.libraries.map(library => (
            <li key={library.id} className={cn("flex h-12 items-center gap-3", settingsRowPadding)}>
              <LibraryIcon aria-hidden className="text-muted-foreground size-5 shrink-0" />
              <span className="min-w-0 grow truncate text-sm">{library.name}</span>
              <span className="text-muted-foreground flex shrink-0 items-center gap-1.5 text-sm">
                {library.permissions === "READ_WRITE" ? (
                  <PencilIcon aria-hidden className="size-3.5" />
                ) : (
                  <EyeIcon aria-hidden className="size-3.5" />
                )}
                {library.permissions === "READ_WRITE" ? "Read & write" : "Read only"}
              </span>
            </li>
          ))
        )}
      </SettingsGroup>

      <Sessions />

      <div className="flex justify-end">
        <Button
          variant="destructive"
          className={cn("max-md:h-12 max-md:w-full max-md:rounded-xl", deleteAccount.offlineClass)}
          onPress={deleteAccount.run}
        >
          <Trash2Icon />
          Delete account
        </Button>
      </div>

      {deleting.item && (
        <DeleteDialog key={deleting.key} user={deleting.item} isOpen={deleting.isOpen} onClose={deleting.close} />
      )}
    </div>
  )
}

export const UsernameForm: FC<{ user: User }> = ({ user }) => {
  const updateUsername = useUpdateUsername()
  const done = useEditDone()
  const form = useForm(
    { username: user.username },
    { validate: { username: value => value.length >= 3 || "Username must be at least 3 characters" } }
  )

  const submit = ({ username }: typeof form.fields) =>
    updateUsername.mutate(
      { id: user.id, username },
      {
        onSuccess: () => {
          toast.success("Username updated")
          done()
        },
      }
    )

  return (
    <Form form={form} onSubmit={submit}>
      <EditBody
        title="Change username"
        description="The name you log in with."
        submit={{ isPending: updateUsername.isPending }}
      >
        <FieldGroup>
          <ManagedInput
            name="username"
            label="Username"
            labelClassName={WIDE_LABEL}
            placeholder="Username"
            autoComplete="username"
            leftIcon={<IdCardIcon />}
          />
        </FieldGroup>
      </EditBody>
    </Form>
  )
}

const PASSWORD_FORM_LABEL = "md:w-44 md:text-sm"

export const PasswordForm: FC<{ user: User }> = ({ user }) => {
  const isOwn = useSession(s => s.userId) === user.id
  const updatePassword = useUpdatePassword()
  const done = useEditDone()
  const password = usePasswordToggle()
  const newPasswordRef = useRef("")
  const form = useForm(
    {
      ownPassword: "",
      newPassword: "",
      confirmPassword: "",
      logoutOtherDevices: true,
      revokeAccessTokens: false,
    },
    {
      keepWhitespace: ["ownPassword", "newPassword", "confirmPassword"],
      validate: {
        ownPassword: requirePassword,
        newPassword: value => value.length >= 6 || "Password must be at least 6 characters",
        confirmPassword: value => {
          if (value.length === 0) return "Please confirm your password"
          return value === newPasswordRef.current || "Passwords do not match"
        },
      },
    }
  )
  useEffect(() => {
    newPasswordRef.current = form.fields.newPassword
  }, [form.fields.newPassword])

  const submit = ({ confirmPassword: _, ...change }: typeof form.fields) =>
    updatePassword.mutate(
      { id: user.id, ...change },
      {
        onSuccess: () => {
          toast.success("Password updated")
          done()
        },
      }
    )

  const passwordInput = (name: keyof typeof form.fields, label: string, autoComplete: string) => (
    <ManagedInput
      name={name}
      label={label}
      labelClassName={PASSWORD_FORM_LABEL}
      type={password.type}
      leftIcon={<LockIcon />}
      autoComplete={autoComplete}
      rightIcon={password.toggle}
    />
  )

  return (
    <Form form={form} onSubmit={submit}>
      <EditBody
        title={isOwn ? "Change password" : `Change password of ${user.username}`}
        submit={{ label: "Update password", isPending: updatePassword.isPending }}
      >
        <FieldGroup>
          {passwordInput("ownPassword", isOwn ? "Current password" : "Your password", "current-password")}
          {passwordInput("newPassword", "New password", "new-password")}
          {passwordInput("confirmPassword", "Confirm password", "new-password")}
          <CheckboxLine
            name="logoutOtherDevices"
            label={isOwn ? "Log out other devices" : "Log out all devices"}
            labelClassName={PASSWORD_FORM_LABEL}
          />
          <CheckboxLine name="revokeAccessTokens" label="Revoke access tokens" labelClassName={PASSWORD_FORM_LABEL} />
        </FieldGroup>
      </EditBody>
    </Form>
  )
}

const DeleteDialog: FC<{ user: User; isOpen: boolean; onClose: () => void }> = ({ user, isOpen, onClose }) => {
  const deleteUser = useDeleteUser()
  return (
    <ConfirmPasswordDialog
      isOpen={isOpen}
      onClose={onClose}
      title="Delete your account?"
      description="This permanently deletes your account and all associated data. It cannot be undone."
      action="Delete account"
      isPending={deleteUser.isPending}
      onConfirm={password =>
        deleteUser.mutate(
          { id: user.id, password },
          {
            onSuccess: async () => {
              await logout()
              window.location.replace(href("/login/:redirectPath?"))
            },
          }
        )
      }
    />
  )
}
