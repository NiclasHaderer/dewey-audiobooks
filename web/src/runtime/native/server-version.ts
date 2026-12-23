import { toast } from "sonner"
import { host } from "../host"

// The app's pages come with the app rather than from the server, so they are built for one API version of the server.
// CI keeps the API compatible in both directions until its version changes, so only a different version can break.
const warnOnMismatch = async () => {
  const { server } = host()
  if (!server.origin()) return
  const { version } = await server.getApiVersion()
  if (version === server.apiVersion) return
  const message = `This app is built for server API version ${server.apiVersion}, but the server runs ${version}. Some things may not work until the app or the server is updated.`
  toast.warning(message, { id: message, duration: Infinity })
}

const check = () => void warnOnMismatch().catch(() => undefined)

export const checkServerVersion = () => {
  check()
  host().server.onSessionChange((session, previous) => {
    if (session.loggedIn && !previous.loggedIn) check()
  })
}
