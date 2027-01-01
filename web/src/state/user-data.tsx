import { FC, ReactNode, useEffect, useState } from "react"
import { publicApi, useSession } from "@dewey/client"
import type { DeweyLoginUser } from "@dewey/client/generated/models"
import { forgetLastKnown } from "@dewey/client/offline"
import { persistKey } from "@dewey/client/persistence"
import { queryClient } from "@dewey/client/query-client"
import { bearerHeader, storedLogin, storeLogin } from "@dewey/client/session"
import { bookDownloads } from "@dewey/downloads"
import { playback } from "@dewey/playback"
import { runtime } from "@dewey/runtime"
import { appSettings } from "@dewey/state/app-settings"
import { recentSearches } from "@dewey/state/recent-searches"
import { decodeJWT } from "@dewey/utils/jwt"

const SEND_POSITIONS_MS = 5_000

const RESET_PENDING = persistKey("reset-pending")

const resetPending = () => runtime.storage.getItem(RESET_PENDING) !== null

// Deleting the downloads is not atomic, so the mark outlives a tab that dies mid-reset and the next start finishes it.
const resetUserData = async () => {
  runtime.storage.setItem(RESET_PENDING, "1")
  forgetLastKnown()
  appSettings.reset()
  recentSearches.clear()
  await runtime.clearCaches()
  await bookDownloads
    .reset()
    .then(() => runtime.storage.removeItem(RESET_PENDING))
    .catch(() => undefined)
}

export const login = async (server: string, credentials: DeweyLoginUser): Promise<void> => {
  const { accessToken } = await publicApi(server).loginUser(credentials)
  const { sub: userId } = decodeJWT(accessToken)
  const owner = storedLogin().userId
  if (resetPending() || (owner !== undefined && owner !== userId)) await resetUserData()
  storeLogin({ server, userId, token: accessToken })
}

export const register = async (server: string, credentials: DeweyLoginUser): Promise<void> => {
  await publicApi(server).registerUser(credentials)
  await login(server, credentials)
}

export const logout = async (): Promise<void> => {
  const { server, token } = storedLogin()
  // The reset deletes the positions that were not sent, and sending them needs the login. A server that never answers
  // must not keep the user logged in.
  await Promise.race([
    runtime.playStates.flushAll().catch(() => undefined),
    new Promise(resolve => setTimeout(resolve, SEND_POSITIONS_MS)),
  ])
  storeLogin({ server })
  await Promise.all([
    resetUserData(),
    token &&
      publicApi(server)
        .logoutUser({ Authorization: bearerHeader(token) })
        .catch(() => undefined),
  ])
}

const useForgetEndedSession = () => {
  useEffect(
    () =>
      useSession.subscribe((current, previous) => {
        if (current.id === previous.id) return
        playback.reset()
        queryClient.clear()
      }),
    []
  )
}

const useFinishPendingReset = () => {
  const [done, setDone] = useState(() => !resetPending())

  useEffect(() => {
    if (!done) void resetUserData().then(() => setDone(true))
  }, [done])

  return done
}

export const UserDataProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useForgetEndedSession()
  return useFinishPendingReset() ? children : null
}
