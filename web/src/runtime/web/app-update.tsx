import { RocketIcon } from "lucide-react"
import { FC } from "react"
import { toast } from "sonner"
import { registerSW } from "virtual:pwa-register"
import { Button } from "@dewey/components/ui/button"
import { RELEASE } from "@dewey/release"
import { host } from "../host"

const UpdateToast: FC<{ release?: string; onReload: () => void; onLater: () => void }> = ({
  release,
  onReload,
  onLater,
}) => (
  <div className="bg-popover text-popover-foreground relative left-1/2 flex w-md max-w-[calc(100vw-2rem)] -translate-x-1/2 gap-4 rounded-2xl border p-5 shadow-lg">
    <div className="bg-primary/10 text-primary flex size-12 shrink-0 items-center justify-center rounded-full">
      <RocketIcon className="size-6" />
    </div>
    <div className="min-w-0 grow">
      <p className="text-lg font-semibold">Update ready</p>
      <p className="text-muted-foreground mt-1">
        {release ? `Reload to go from ${RELEASE} to ${release}.` : "Reload to use the new version of Dewey."} A playing
        book pauses and keeps its place.
      </p>
      <div className="mt-4 flex justify-end gap-2">
        <Button variant="ghost" size="lg" onPress={onLater}>
          Later
        </Button>
        <Button size="lg" onPress={onReload}>
          Reload
        </Button>
      </div>
    </div>
  </div>
)

const newRelease = async () => {
  const { release } = await host().server.getApiVersion()
  return release === RELEASE ? undefined : release
}

const showUpdateToast = async (reload: () => void) => {
  const release = await newRelease().catch(() => undefined)
  toast.custom(id => <UpdateToast release={release} onReload={reload} onLater={() => toast.dismiss(id)} />, {
    duration: Infinity,
    className: "w-full",
  })
}

// Switching to a new build reloads the page, which would cut off a book that is playing, so it waits for a tap.
export const registerAppUpdates = () => {
  const update = registerSW({ onNeedRefresh: () => void showUpdateToast(() => void update()) })
}
