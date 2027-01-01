import { useMutation, useQuery } from "@tanstack/react-query"
import {
  Api,
  DeweyChangePassword,
  DeweyCreateUser,
  DeweyModifyPermissions,
  DeweyRenameUser,
  UUID,
  UpdateUserPermissions,
} from "@dewey/client"
import { invalidate } from "@dewey/client/query-client"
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
      ...access
    }: { id: UUID } & DeweyRenameUser & DeweyModifyPermissions<UpdateUserPermissions>) => {
      // First, because only this checks the password, and a wrong one must not rename the user either
      await Api.updatePermissions({ id }, access)
      return Api.updateUsername({ id }, { username })
    },
    // The permissions are already saved when only the new name is refused
    onError: () => invalidate(invalidates.membership),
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
    mutationFn: ({ id, ...change }: { id: UUID } & DeweyChangePassword) => Api.updatePassword({ id }, change),
  })

export const useDeleteUser = () =>
  useMutation({
    meta: { action: "delete the user", invalidates: invalidates.membership },
    mutationFn: ({ id, password }: { id: UUID; password: string }) => Api.deleteUser({ id }, { password }),
  })
