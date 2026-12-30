import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, DeweyCreateUser, DeweyRenameUser, UUID, UpdateUserPermissions } from "@dewey/client"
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
      currentPassword,
      permissions,
    }: {
      id: UUID
      username: string
      currentPassword: string
      permissions: UpdateUserPermissions
    }) => {
      await Api.updateUsername({ id }, { username, currentPassword })
      return Api.updatePermissions({ id }, { permissions, currentPassword })
    },
  })

export const useUpdateUsername = () =>
  useMutation({
    meta: { action: "change the username", invalidates: invalidates.membership },
    mutationFn: ({ id, ...rename }: { id: UUID } & DeweyRenameUser) => Api.updateUsername({ id }, rename),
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
    mutationFn: ({ id, password }: { id: UUID; password: string }) => Api.deleteUser({ id }, { password }),
  })
