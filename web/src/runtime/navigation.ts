import type { BaseLocationHook, BaseSearchHook } from "wouter"

export type Tab = "home" | "browse" | "search" | "downloads" | "you"

export interface Navigation {
  // For wouter's router, so every link and page moves through here.
  useLocation: BaseLocationHook
  useSearch: BaseSearchHook
  navigate: (to: string, options?: { replace?: boolean }) => void
  canGoBack: () => boolean
  back: () => void
  // Until the returned function is called. In the app, going back then closes the newest one instead of the page.
  closeOnBack: (close: () => void) => () => void
  // Undefined on a page that belongs to no tab.
  useTab: () => Tab | undefined
  // Returns whether the tab already showed its first page.
  openTab: (tab: Tab, firstPage: string) => boolean
  // Forgets the pages of a tab, unless it is the open one.
  closeTab: (tab: Tab) => void
  // Stays the same when the user comes back to a page. Undefined where pages do not keep their scroll position.
  usePageId: () => number | undefined
}

const TAB_PATHS: [Tab, RegExp][] = [
  ["home", /^\/$/],
  ["browse", /^\/libraries(\/|$)/],
  ["search", /^\/search(\/|$)/],
  ["downloads", /^\/downloads(\/|$)/],
  ["you", /^\/(you|settings|account)(\/|$)/],
]

export const tabOf = (pathname: string): Tab | undefined => TAB_PATHS.find(([, path]) => path.test(pathname))?.[0]
