import { useOnMount } from "@dewey/hooks/use-lifecycle"
import { href } from "@dewey/hrefs"
import { logout } from "@dewey/state/user-data"

export const LogoutOutlet = () => {
  useOnMount(async () => {
    await logout()
    // Full reload to drop all in-memory state (current user, audiobook cache, ...).
    window.location.replace(href("/login/:redirectPath?"))
  })

  return <></>
}
