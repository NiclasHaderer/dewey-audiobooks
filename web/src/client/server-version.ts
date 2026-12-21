import { toast } from "sonner"
import { Api } from "@dewey/client"
import { isNativeApp, serverOrigin } from "./server"

// The app's pages come with the app rather than from the server, so they are built for one API version of the server.
// CI keeps the API compatible in both directions until its version changes, so only a different version can break.
export const warnOnServerVersionMismatch = async () => {
  if (!isNativeApp || !serverOrigin()) return
  const { version } = await Api.getApiVersion()
  if (version === Api.apiVersion) return
  const message = `This app is built for server API version ${Api.apiVersion}, but the server runs ${version}. Some things may not work until the app or the server is updated.`
  toast.warning(message, { id: message, duration: Infinity })
}
