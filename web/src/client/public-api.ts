import { DeweyApiError } from "./api-error"
import { createApi } from "./generated/api-client"
import { ApiResponse } from "./generated/client"
import { sendTo } from "./server"
import { noteServerReached } from "./server-reachability"

export type Throwing<A> = {
  [K in keyof A]: A[K] extends (...args: infer P) => Promise<ApiResponse<infer R>> ? (...args: P) => Promise<R> : A[K]
}

type RawCall = (...args: unknown[]) => Promise<unknown>

export const unwrap = async <T>(response: Promise<ApiResponse<T>>): Promise<T> => {
  const result = await response
  noteServerReached(result.success || result.status !== undefined)
  if (!result.success) throw new DeweyApiError(result)
  return result.body
}

const isApiResponse = (value: unknown): value is ApiResponse<unknown> =>
  typeof value === "object" && value !== null && "success" in value

// Sockets come out of the same client but are no response, so they are handed over as they are
export const throwing = <A extends object>(api: A): Throwing<A> =>
  Object.fromEntries(
    Object.entries(api).map(([name, entry]) => [
      name,
      typeof entry === "function"
        ? async (...args: unknown[]) => {
            const result = await (entry as RawCall)(...args)
            return isApiResponse(result) ? unwrap(Promise.resolve(result)) : result
          }
        : entry,
    ])
  ) as Throwing<A>

// Logging in names a server that is not the stored one yet
export const publicApi = (origin: string) =>
  throwing(
    createApi(
      {},
      [],
      sendTo(() => origin)
    )
  )
