import { runtime } from "@dewey/runtime"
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

const LAST_KNOWN = persistKey("last-known")

const storedAnswers = () => JSON.parse(runtime.storage.getItem(LAST_KNOWN) ?? "{}") as Record<string, unknown>

// Keeps the latest answer of a small response the first page needs, such as the libraries. The next start shows it at
// once, because a server that cannot be reached can take minutes to fail. It counts as stale, so the server's answer
// follows. Only for data that is safe to show a little out of date.
export const lastKnown = <T>(name: string, fetch: () => Promise<T>, offline?: () => T) => {
  const stored = () => storedAnswers()[name] as T | undefined
  return {
    queryFn: (): Promise<T> =>
      orOffline(async () => {
        const value = await fetch()
        runtime.storage.setItem(LAST_KNOWN, JSON.stringify({ ...storedAnswers(), [name]: value }))
        return value
      }, offline ?? stored),
    initialData: stored,
    initialDataUpdatedAt: 0,
  }
}

export const forgetLastKnown = () => runtime.storage.removeItem(LAST_KNOWN)
