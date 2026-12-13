import { isNetworkError } from "./api-error"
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

const LAST_KNOWN = persistKey("last-known.")

// Keeps the latest answer of a small response the app shell needs, such as the libraries, so it still renders
// offline. Only for data that is safe to show a little out of date.
export const lastKnown =
  <T>(name: string, fetch: () => Promise<T>) =>
  (): Promise<T> =>
    orOffline(
      async () => {
        const value = await fetch()
        localStorage.setItem(LAST_KNOWN + name, JSON.stringify(value))
        return value
      },
      () => {
        const saved = localStorage.getItem(LAST_KNOWN + name)
        return saved === null ? undefined : (JSON.parse(saved) as T)
      }
    )

export const forgetLastKnown = () => {
  const keys = Array.from({ length: localStorage.length }, (_, index) => localStorage.key(index))
  for (const key of keys) if (key?.startsWith(LAST_KNOWN)) localStorage.removeItem(key)
}
