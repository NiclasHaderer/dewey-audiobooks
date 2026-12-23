import { create } from "zustand"
import { runtime } from "@dewey/runtime"
import { decodeJWT } from "@dewey/utils/jwt"
import type { UUID } from "./generated/models"
import { persistKey } from "./persistence"

const LOGIN = persistKey("login")

// The token goes once the session has ended. The server and the user stay, because what is on the device is still that
// user's until someone else logs in.
interface Login {
  server: string
  userId?: UUID
  token?: string
}

export const storedLogin = (): Login => JSON.parse(runtime.storage.getItem(LOGIN) ?? '{"server":""}') as Login

interface Session {
  loggedIn: boolean
  userId?: UUID
  id?: UUID
}

const sessionOf = ({ userId, token }: Login): Session =>
  token ? { loggedIn: true, userId, id: decodeJWT(token).tid } : { loggedIn: false, userId }

export const useSession = create<Session>()(() => sessionOf(storedLogin()))

export const storeLogin = (login: Login) => {
  runtime.storage.setItem(LOGIN, JSON.stringify(login))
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

export const authorizedFetch = async (url: string, init: RequestInit = {}): Promise<Response> => {
  const authorization = authorizationHeader()
  const headers = new Headers(init.headers)
  if (authorization) headers.set("Authorization", authorization)
  const response = await fetch(url, { ...init, headers })
  // The user can have logged in again while the request was on its way.
  if (response.status === 401 && authorization && authorization === authorizationHeader()) {
    storeLogin({ ...storedLogin(), token: undefined })
  }
  return response
}
