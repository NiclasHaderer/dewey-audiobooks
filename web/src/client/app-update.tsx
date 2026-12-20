import { SparklesIcon } from "lucide-react"
import { FC } from "react"
import { toast } from "sonner"
import { registerSW } from "virtual:pwa-register"
import { Button } from "@dewey/components/ui/button"
import { isNativeApp } from "./server"
import { watchServerBuild } from "./server-build"

const UpdateToast: FC<{ onReload: () => void; onLater: () => void }> = ({ onReload, onLater }) => (
  <div className="bg-popover text-popover-foreground flex w-full items-center gap-3 rounded-xl border p-4 shadow-lg">
    <div className="bg-primary/10 text-primary flex size-10 shrink-0 items-center justify-center rounded-full">
      <SparklesIcon className="size-5" />
    </div>
    <p className="min-w-0 grow text-sm font-medium">Update ready</p>
    <Button variant="ghost" size="sm" onPress={onLater}>
      Later
    </Button>
    <Button size="sm" onPress={onReload}>
      Reload
    </Button>
  </div>
)

const showUpdateToast = (reload: () => void) =>
  toast.custom(id => <UpdateToast onReload={reload} onLater={() => toast.dismiss(id)} />, { duration: Infinity })

// Switching to a new build reloads the page, which would cut off a book that is playing, so it waits for a tap.
export const registerAppUpdates = () => {
  if (isNativeApp) return watchServerBuild(showUpdateToast)
  const update = registerSW({ onNeedRefresh: () => showUpdateToast(() => void update()) })
}
