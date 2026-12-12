import { toast } from "sonner"
import { registerSW } from "virtual:pwa-register"

// Switching to a new build reloads the page, which would cut off a book that is playing, so it waits for a tap.
export const registerAppUpdates = () => {
  const update = registerSW({
    onNeedRefresh: () =>
      toast("A new version is available", {
        duration: Infinity,
        action: { label: "Reload", onClick: () => void update() },
      }),
  })
}
