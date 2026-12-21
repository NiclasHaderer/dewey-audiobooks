import { FC, ReactNode, useEffect } from "react"
import { runtime } from "@dewey/runtime"
import { decodeJWT, Jwt } from "@dewey/utils/jwt"
import { persistedStore } from "./app-storage"
import { ApiError, ApiResponse, ApiSuccess } from "./generated/client"
import { DeweyLoginUser } from "./generated/models"
import { PublicApi } from "./public-api"
import { queryClient } from "./query-client"

const LOGIN = persistKey("login")

export type RefreshResult = "ok" | "failed" | "offline"

export const SESSION_EXPIRED: ApiError = { success: false, error: "Session expired", status: 401 }
export const OFFLINE: ApiError = { success: false, error: "You are offline" }
const NOT_LOGGED_IN: ApiError = { success: false, error: "Not logged in", status: 401 }

const SIGNED_OUT: Session = { loggedIn: false, accessTokenStr: undefined, accessToken: undefined }

const signedIn = (accessToken: string): Session => ({
  loggedIn: true,
  accessTokenStr: accessToken,
  accessToken: decodeJWT(accessToken),
})

// Only the token is stored, which the app's player renews and stores in the same shape while no page runs.
export const useSession = persistedStore<Session, { accessTokenStr?: string }>("session", (): Session => SIGNED_OUT, {
  version: 1,
  partialize: ({ accessTokenStr }) => ({ accessTokenStr }),
  merge: (stored, current) => {
    const token = (stored as { accessTokenStr?: string } | undefined)?.accessTokenStr
    return token ? signedIn(token) : current
  },
})

const adopt = (accessToken: string): void => {
  useSession.setState(signedIn(accessToken), true)
}

export const storedLogin = (): Login => JSON.parse(localStorage.getItem(LOGIN) ?? '{"server":""}') as Login

interface Session {
  loggedIn: boolean
  userId?: UUID
  id?: UUID
}

const sessionOf = ({ userId, token }: Login): Session =>
  token ? { loggedIn: true, userId, id: decodeJWT(token).tid } : { loggedIn: false, userId }

export const useSession = create<Session>()(() => sessionOf(storedLogin()))

export const storeLogin = (login: Login) => {
  localStorage.setItem(LOGIN, JSON.stringify(login))
  useSession.setState(sessionOf(login), true)
}

window.addEventListener("storage", ({ key }) => {
  if (key !== LOGIN) return
  const { userId } = useSession.getState()
  useSession.setState(sessionOf(storedLogin()), true)
  // The downloads and settings this tab holds in memory belong to the user it was opened for.
  if (useSession.getState().userId !== userId) window.location.reload()
})

export const bearerHeader = (token: string) => `Bearer ${token}`

export const authorizationHeader = (): string | undefined => {
  const { token } = storedLogin()
  return token && bearerHeader(token)
}

let refreshInFlight: Promise<RefreshResult> | undefined

const refresh = (): Promise<RefreshResult> => {
  refreshInFlight ??= runtime
    .renewSession()
    .then((renewed): RefreshResult => {
      if (typeof renewed === "string") return renewed
      adopt(renewed.accessToken)
      return "ok"
    })
    .finally(() => (refreshInFlight = undefined))
  return refreshInFlight
}

const renew = async (): Promise<RefreshResult> => {
  const refreshed = await refresh()
  if (refreshed === "failed") await end()
  return refreshed
}

export const session = { login, register, end, renew }

export const bearerHeader = (accessToken: string) => `Bearer ${accessToken}`

const bearer = (): ApiSuccess<string> => ({ success: true, body: bearerHeader(useSession.getState().accessTokenStr!) })

export const renewedAuthorizationHeader = async (): Promise<ApiResponse<string>> => {
  const refreshed = await renew()
  if (refreshed === "offline") return OFFLINE
  if (refreshed === "failed") return SESSION_EXPIRED
  return bearer()
}

export const authorizationHeader = async (): Promise<ApiResponse<string>> => {
  const current = useSession.getState()
  if (!current.loggedIn) return NOT_LOGGED_IN
  if (dueForRenewal(current.accessToken)) return renewedAuthorizationHeader()
  return bearer()
}

const RENEW_LEEWAY_MS = 30_000
const RENEW_CHECK_MS = 15_000

const dueForRenewal = (token: Jwt): boolean => token.payload.exp * 1000 - RENEW_LEEWAY_MS <= Date.now()

const useRenewWhileLoggedIn = () => {
  const loggedIn = useSession(s => s.loggedIn)

  useEffect(() => {
    if (!loggedIn) return

    const renewIfDue = () => {
      const token = useSession.getState().accessToken
      if (token && dueForRenewal(token)) void renew()
    }

    renewIfDue()
    const timer = setInterval(renewIfDue, RENEW_CHECK_MS)
    return () => clearInterval(timer)
  }, [loggedIn])
}

export const SessionProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useRenewWhileLoggedIn()
  return children
}
