import { useSyncExternalStore } from "react"
import type { Navigation } from "../navigation"
import { closeOnBack } from "./back-button"
import { createTabStacks } from "./tab-stacks"

const stacks = createTabStacks(location.pathname + location.search)

// Keeps the page when the WebView reloads.
stacks.subscribe(() => history.replaceState(null, "", stacks.current().url))

const currentUrl = () => new URL(stacks.current().url, location.origin)

const navigate: Navigation["navigate"] = (to, options) => {
  const { pathname, search } = new URL(to, currentUrl())
  stacks.navigate(pathname + search, options)
}

export const nativeNavigation: Navigation = {
  useLocation: () => [useSyncExternalStore(stacks.subscribe, () => currentUrl().pathname), navigate],
  useSearch: () => useSyncExternalStore(stacks.subscribe, () => currentUrl().search),
  navigate,
  canGoBack: stacks.canGoBack,
  back: stacks.back,
  closeOnBack,
  useTab: () => useSyncExternalStore(stacks.subscribe, stacks.tab),
  openTab: stacks.openTab,
  closeTab: stacks.closeTab,
  usePageId: () => useSyncExternalStore(stacks.subscribe, () => stacks.current().id),
}
