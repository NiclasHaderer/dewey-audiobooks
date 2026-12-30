import { navigate, useBrowserLocation, usePathname, useSearch } from "wouter/use-browser-location"
import { type Navigation, tabOf } from "../navigation"

export const webNavigation: Navigation = {
  useLocation: useBrowserLocation,
  useSearch,
  navigate,
  canGoBack: () => "navigation" in window && navigation.canGoBack,
  back: () => history.back(),
  closeOnBack: close => {
    window.addEventListener("popstate", close)
    return () => window.removeEventListener("popstate", close)
  },
  useTab: () => tabOf(usePathname()),
  openTab: (_tab, firstPage) => {
    const alreadyOpen = location.pathname === firstPage
    if (!alreadyOpen) navigate(firstPage)
    return alreadyOpen
  },
  closeTab: () => {},
  usePageId: () => undefined,
}
