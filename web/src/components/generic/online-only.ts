import { toast } from "sonner"
import type { NavEntry } from "@dewey/components/menu/settings-nav"
import { useOnline } from "@dewey/hooks/online-status"

const explainOffline = () => toast("Not available offline", { description: "This needs a connection to the server." })

// Offline the action stays pressable but looks disabled, and pressing it says why. A disabled control could not say
// so: it takes no presses, and a tooltip never shows on a touch screen.
export const useOnlineOnly = (run: () => void, worksOffline = false) => {
  const online = useOnline()
  return online || worksOffline ? { run, offlineClass: undefined } : { run: explainOffline, offlineClass: "opacity-50" }
}

// The same for a way into a page that needs the server. A link keeps its href and its click is stopped instead; a menu
// item drops its href, since its navigation cannot be stopped from its action.
export const useOnlineOnlyNav = ({ href, needsServer }: Pick<NavEntry, "href" | "needsServer">) => {
  const online = useOnline()
  if (online || !needsServer) return { href, onClick: undefined, onAction: undefined, offlineClass: undefined }
  return {
    href: undefined,
    onClick: (event: { preventDefault: () => void }) => {
      event.preventDefault()
      explainOffline()
    },
    onAction: explainOffline,
    offlineClass: "opacity-50",
  }
}
