import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, DeweyCreateUser, UUID, UpdateUserPermissions } from "@dewey/client"
import { invalidates, queries } from "./query-definitions"

export const useUsers = () => useQuery(queries.users)

export const useUser = (userId: UUID) =>
  useQuery({ ...queries.users, select: users => users.find(user => user.id === userId) })

export const useRegistration = (enabled: boolean) => useQuery({ ...queries.registration, enabled })

export const useCreateUser = () =>
  useMutation({
    meta: { action: "create the user", invalidates: invalidates.membership },
    mutationFn: (user: DeweyCreateUser<UpdateUserPermissions>) => Api.createUser(user),
  })

export const useUpdateUser = () =>
  useMutation({
    meta: { action: "save the user", invalidates: invalidates.membership },
    mutationFn: async ({
      id,
      username,
      permissions,
    }: {
      id: UUID
      username: string
      permissions: UpdateUserPermissions
    }) => {
      await Api.updateUsername({ id }, { username })
      return Api.updatePermissions({ id }, { permissions })
    },
  })

export const useUpdateUsername = () =>
  useMutation({
    meta: { action: "change the username", invalidates: invalidates.membership },
    mutationFn: ({ id, username }: { id: UUID; username: string }) => Api.updateUsername({ id }, { username }),
  })

// The server revokes every access token of the user along with the old password
export const useUpdatePassword = () =>
  useMutation({
    meta: { action: "change the password", invalidates: [...invalidates.accessTokens, ...invalidates.sessions] },
    mutationFn: ({ id, currentPassword, newPassword }: { id: UUID; currentPassword: string; newPassword: string }) =>
      Api.updatePassword({ id }, { currentPassword, newPassword }),
  })

export const useDeleteUser = () =>
  useMutation({
    meta: { action: "delete the user", invalidates: invalidates.membership },
    mutationFn: (id: UUID) => Api.deleteUser({ id }),
  })
