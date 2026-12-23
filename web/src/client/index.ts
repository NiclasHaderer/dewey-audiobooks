import { createApi } from "./generated/api-client"
import { httpInterceptor } from "./http-interceptor.ts"
import { throwing } from "./public-api"
import { sendTo, serverOrigin, serverSocket } from "./server"

export * from "./generated/models"
export * from "./api-error"
export * from "./public-api"
export { useSession } from "./session"

export const Api = throwing(
  createApi({}, import.meta.env.DEV ? [httpInterceptor] : [], sendTo(serverOrigin), [], serverSocket)
)
