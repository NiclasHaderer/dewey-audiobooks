import { TriangleAlertIcon } from "lucide-react"
import { Button } from "@dewey/components/ui/button"
import { RELEASE } from "@dewey/release"
import { host } from "../host"
import { showNotice } from "../notice"

// The app's pages come with the app rather than from the server, so they are built for one API version of the server.
// CI keeps the API compatible in both directions until its version changes, so only a different version can break.
const warnOnMismatch = async () => {
  const { server } = host()
  if (!server.origin()) return
  const { version, release } = await server.getApiVersion()
  if (version === server.apiVersion) return
  const older = server.apiVersion.localeCompare(version, undefined, { numeric: true }) < 0 ? "app" : "server"
  // Two development builds have the same release, and a server from before releases has none.
  const difference =
    release && release !== RELEASE
      ? `This app is ${RELEASE}, but your server is ${release}.`
      : "This app and your server do not fit together."
  showNotice({
    id: "server-version",
    Icon: TriangleAlertIcon,
    title: `Update the ${older}`,
    text: `${difference} Some things may not work until you update the ${older}.`,
    buttons: dismiss => (
      <Button size="lg" onPress={dismiss}>
        OK
      </Button>
    ),
  })
}

const check = () => void warnOnMismatch().catch(() => undefined)

export const checkServerVersion = () => {
  check()
  host().server.onSessionChange((session, previous) => {
    if (session.loggedIn && !previous.loggedIn) check()
  })
}
