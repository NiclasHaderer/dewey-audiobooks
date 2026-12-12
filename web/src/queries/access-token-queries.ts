import { useMutation, useQuery } from "@tanstack/react-query"
import { Api, CreateAccessToken, UpdateAccessToken, UUID } from "@dewey/client"
import { invalidates, queries } from "./query-definitions"

export const useAccessTokens = () => useQuery(queries.accessTokens)

export const useAccessToken = (tokenId: UUID) =>
  useQuery({ ...queries.accessTokens, select: tokens => tokens.find(token => token.id === tokenId) })

export const useCreateAccessToken = () =>
  useMutation({
    meta: { action: "create the access token", invalidates: invalidates.accessTokens },
    mutationFn: (token: CreateAccessToken) => Api.createAccessToken(token),
  })

export const useUpdateAccessToken = () =>
  useMutation({
    meta: { action: "update the access token", invalidates: invalidates.accessTokens },
    mutationFn: ({ tokenId, update }: { tokenId: UUID; update: UpdateAccessToken }) =>
      Api.updateAccessToken({ id: tokenId }, update),
  })

export const useRevealAccessToken = () =>
  useMutation({
    meta: { action: "show the access token" },
    mutationFn: ({ tokenId, password }: { tokenId: UUID; password: string }) =>
      Api.revealAccessToken({ id: tokenId }, { password }),
  })

export const useRevokeAccessToken = () =>
  useMutation({
    meta: { action: "revoke the access token", invalidates: invalidates.accessTokens },
    mutationFn: ({ tokenId, password }: { tokenId: UUID; password: string }) =>
      Api.revokeAccessToken({ id: tokenId }, { password }),
  })
