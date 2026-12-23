import { RocketIcon } from "lucide-react"
import { registerSW } from "virtual:pwa-register"
import { Button } from "@dewey/components/ui/button"
import { RELEASE } from "@dewey/release"
import { host } from "../host"
import { showNotice } from "../notice"

const newRelease = async () => {
  const { release } = await host().server.getApiVersion()
  return release === RELEASE ? undefined : release
}

const showUpdate = async (reload: () => void) => {
  const release = await newRelease().catch(() => undefined)
  const change = release ? `Reload to go from ${RELEASE} to ${release}.` : "Reload to use the new version of Dewey."
  showNotice({
    id: "update",
    Icon: RocketIcon,
    title: "Update ready",
    text: `${change} A playing book pauses and keeps its place.`,
    buttons: dismiss => (
      <>
        <Button variant="ghost" size="lg" onPress={dismiss}>
          Later
        </Button>
        <Button size="lg" onPress={reload}>
          Reload
        </Button>
      </>
    ),
  })
}

// Switching to a new build reloads the page, which would cut off a book that is playing, so it waits for a tap.
export const registerAppUpdates = () => {
  const update = registerSW({ onNeedRefresh: () => void showUpdate(() => void update()) })
}
