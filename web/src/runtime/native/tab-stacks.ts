import { type Tab, tabOf } from "../navigation"

// The same page keeps its id while the player is open on top of it.
type Page = { id: number; url: string }

type State = { tab: Tab; stacks: Partial<Record<Tab, Page[]>> }

const FIRST_PAGES: Record<Tab, string> = {
  home: "/",
  browse: "/libraries",
  search: "/search",
  downloads: "/downloads",
  you: "/you",
}

const pathOf = (url: string) => url.split("?")[0]

const hasPlayer = (url: string) => new URLSearchParams(url.split("?")[1]).has("player")

const withoutPlayer = (url: string) => {
  const params = new URLSearchParams(url.split("?")[1])
  params.delete("player")
  return params.size > 0 ? `${pathOf(url)}?${params}` : pathOf(url)
}

const isOutsideTabs = (url: string) => /^\/(login|register|logout)(\/|$)/.test(pathOf(url))

// The sections of a library are next to each other, not on top of each other, so each is a first page.
const isLibrarySection = (path: string) => /^\/libraries\/[^/]+(\/[^/]+)?$/.test(path)

const libraryOf = (url: string) => /^\/libraries\/([^/]+)/.exec(url)?.[1]

const isFirstPage = (url: string) => Object.values(FIRST_PAGES).includes(pathOf(url)) || isLibrarySection(pathOf(url))

// Every tab keeps the pages opened in it, and going back stays within the tab.
export const createTabStacks = (startUrl: string) => {
  let nextId = 0
  const page = (url: string): Page => ({ id: nextId++, url })

  const startAt = (url: string): State => {
    if (hasPlayer(url)) {
      const { tab, stacks } = startAt(withoutPlayer(url))
      const below = stacks[tab]!
      return { tab, stacks: { [tab]: [...below, { id: below.at(-1)!.id, url }] } }
    }
    const tab = tabOf(pathOf(url)) ?? "home"
    const onFirstPage = isFirstPage(url) || isOutsideTabs(url)
    return { tab, stacks: { [tab]: onFirstPage ? [page(url)] : [page(FIRST_PAGES[tab]), page(url)] } }
  }

  let state = startAt(startUrl)
  const listeners = new Set<() => void>()

  const stack = () => state.stacks[state.tab]!
  const current = () => stack().at(-1)!

  const set = (next: State) => {
    state = next
    listeners.forEach(listener => listener())
  }
  const show = (tab: Tab, pages: Page[]) => set({ tab, stacks: { ...state.stacks, [tab]: pages } })

  const replace = (url: string) => {
    const { id } = current()
    const before = stack().filter(page => page.id !== id)
    show(state.tab, [...before, ...(hasPlayer(url) ? [{ id, url: withoutPlayer(url) }] : []), { id, url }])
  }

  const navigate = (url: string, options?: { replace?: boolean }) => {
    if (isOutsideTabs(url) !== isOutsideTabs(current().url)) return set(startAt(url))
    if (options?.replace && (hasPlayer(url) || pathOf(url) === pathOf(current().url) || !isFirstPage(url)))
      return replace(url)
    if (hasPlayer(url)) return show(state.tab, [...stack(), { id: current().id, url }])
    if (isFirstPage(url)) {
      const tab = tabOf(pathOf(url))!
      const first = state.stacks[tab]?.[0]
      return show(tab, [first && pathOf(first.url) === pathOf(url) ? { id: first.id, url } : page(url)])
    }
    // A link in the player closes it, so going back does not open it again.
    const pages = stack().filter(({ url }) => !hasPlayer(url))
    show(state.tab, pathOf(pages.at(-1)!.url) === pathOf(url) ? pages : [...pages, page(url)])
  }

  const openTab = (tab: Tab, firstPage: string) => {
    if (tab !== state.tab) {
      const pages = state.stacks[tab]
      // Without a library, browse sends admins to the settings instead.
      show(tab, pages && isFirstPage(pages[0].url) ? pages : [page(firstPage)])
      return false
    }
    const [first] = stack()
    // The library of the open page may have been deleted.
    const isOpen = isFirstPage(first.url) && libraryOf(first.url) === libraryOf(firstPage)
    if (isOpen && stack().length === 1) return true
    show(tab, [isOpen ? first : page(firstPage)])
    return false
  }

  return {
    current,
    tab: () => (isOutsideTabs(current().url) ? undefined : state.tab),
    navigate,
    openTab,
    closeTab: (tab: Tab) => {
      if (tab !== state.tab) set({ ...state, stacks: { ...state.stacks, [tab]: undefined } })
    },
    canGoBack: () => stack().length > 1,
    back: () => {
      if (stack().length > 1) show(state.tab, stack().slice(0, -1))
    },
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => void listeners.delete(listener)
    },
  }
}
