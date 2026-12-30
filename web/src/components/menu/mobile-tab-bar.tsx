import { cn } from "cn"
import { FC, useState } from "react"
import {
  BrowseTabIcon,
  DownloadsTabIcon,
  HomeTabIcon,
  SearchTabIcon,
  TabIconProps,
  YouTabIcon,
} from "@dewey/components/icons/tab-icons"
import { Link } from "@dewey/components/link.tsx"
import { downloadsDestination, homeDestination, sectionHref } from "@dewey/components/menu/library-nav"
import { useActiveLibraryId } from "@dewey/hooks/use-current-library"
import { href } from "@dewey/hrefs"
import { runtime, type Tab } from "@dewey/runtime"

const focusSearchInput = () => {
  const input = document.querySelector<HTMLInputElement>("[data-search-input]")
  input?.focus()
  input?.select()
}

type TabLink = {
  tab: Tab
  href: string
  Icon: FC<TabIconProps>
  label: string
  onRetap?: () => void
}

const scrollContentToTop = () => {
  document.querySelector("main:not([data-inactive] main)")?.scrollTo({ top: 0, behavior: "smooth" })
  document.querySelector("[data-scroll-area]")?.scrollTo({ top: 0, behavior: "smooth" })
}

export const MobileTabBar: FC = () => {
  const currentTab = runtime.navigation.useTab()
  const libraryId = useActiveLibraryId()
  const [retapCount, setRetapCount] = useState(0)

  const tabs: TabLink[] = [
    { tab: "home", href: homeDestination.href, Icon: HomeTabIcon, label: "Home" },
    {
      tab: "browse",
      href: sectionHref(libraryId),
      Icon: BrowseTabIcon,
      label: "Browse",
    },
    {
      tab: "search",
      href: href("/search"),
      Icon: SearchTabIcon,
      label: "Search",
      onRetap: focusSearchInput,
    },
    {
      tab: "downloads",
      href: downloadsDestination.href,
      Icon: DownloadsTabIcon,
      label: downloadsDestination.label,
    },
    {
      tab: "you",
      href: href("/you"),
      Icon: YouTabIcon,
      label: "You",
    },
  ]

  return (
    <nav className="flex h-14 [touch-action:manipulation] items-stretch select-none [-webkit-tap-highlight-color:transparent] md:hidden">
      {tabs.map(({ tab, href, Icon, label, onRetap }) => {
        const active = tab === currentTab
        return (
          <Link
            key={label}
            href={href}
            aria-current={active ? "page" : undefined}
            onClick={event => {
              event.preventDefault()
              if (runtime.navigation.openTab(tab, href)) {
                scrollContentToTop()
                onRetap?.()
              }
              if (active) setRetapCount(count => count + 1)
            }}
            className={cn(
              "focus-visible:ring-ring/50 flex flex-1 flex-col items-center justify-center gap-1 rounded-md text-[10px] font-medium whitespace-nowrap transition-colors outline-none focus-visible:ring-3",
              active ? "text-primary" : "text-muted-foreground"
            )}
          >
            <Icon active={active} retap={retapCount} className="size-6" />
            {label}
          </Link>
        )
      })}
    </nav>
  )
}
