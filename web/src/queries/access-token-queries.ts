import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Api, CreateAccessToken, UpdateAccessToken, UUID } from "@dewey/client"
import { queries } from "./query-definitions"

export const useAccessTokens = () => useQuery(queries.accessTokens)

export const useAccessToken = (tokenId: UUID) =>
  useQuery({ ...queries.accessTokens, select: tokens => tokens.find(token => token.id === tokenId) })

export const useCreateAccessToken = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "create the access token" },
    mutationFn: (token: CreateAccessToken) => Api.createAccessToken(token),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queries.accessTokens.queryKey }),
  })
}

export const useUpdateAccessToken = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "update the access token" },
    mutationFn: ({ tokenId, update }: { tokenId: UUID; update: UpdateAccessToken }) =>
      Api.updateAccessToken({ id: tokenId }, update),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queries.accessTokens.queryKey }),
  })
}

export const useRevealAccessToken = () =>
  useMutation({
    meta: { action: "show the access token" },
    mutationFn: ({ tokenId, password }: { tokenId: UUID; password: string }) =>
      Api.revealAccessToken({ id: tokenId }, { password }),
  })

export const useRevokeAccessToken = () => {
  const queryClient = useQueryClient()
  return useMutation({
    meta: { action: "revoke the access token" },
    mutationFn: ({ tokenId, password }: { tokenId: UUID; password: string }) =>
      Api.revokeAccessToken({ id: tokenId }, { password }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queries.accessTokens.queryKey }),
  })
}
