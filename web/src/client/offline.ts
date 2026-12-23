import { isNetworkError } from "./api-error"
import { appStorage } from "./app-storage"
import { persistKey } from "./persistence"

// Answers locally when the server cannot be reached; rethrows when there is no local answer.
export const orOffline = async <T>(
  online: () => Promise<T>,
  offline: () => T | undefined | Promise<T | undefined>
): Promise<T> => {
  try {
    return await online()
  } catch (error) {
    const answer = isNetworkError(error) ? await offline() : undefined
    if (answer === undefined) throw error
    return answer
  }
}

const LAST_KNOWN = persistKey("last-known")

const storedAnswers = () => JSON.parse(appStorage.getItem(LAST_KNOWN) ?? "{}") as Record<string, unknown>

// Keeps the latest answer of a small response the app shell needs, such as the libraries, so it still renders
// offline. Only for data that is safe to show a little out of date.
export const lastKnown =
  <T>(name: string, fetch: () => Promise<T>) =>
  (): Promise<T> =>
    orOffline(
      async () => {
        const value = await fetch()
        appStorage.setItem(LAST_KNOWN, JSON.stringify({ ...storedAnswers(), [name]: value }))
        return value
      },
      () => storedAnswers()[name] as T | undefined
    )

export const forgetLastKnown = () => appStorage.removeItem(LAST_KNOWN)
