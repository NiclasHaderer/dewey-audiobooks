import { cn } from "cn"
import { LucideIcon, PanelLeftCloseIcon, PanelLeftOpenIcon } from "lucide-react"
import { motion } from "motion/react"
import { createContext, FC, ReactNode, useCallback, useContext, useLayoutEffect, useMemo, useState } from "react"
import { Button } from "react-aria-components"
import { createPortal } from "react-dom"
import { NavItem } from "@dewey/components/menu/nav-item"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { preferences, usePreferences } from "@dewey/state/preferences"

export type SideMenuEntry = {
  href: string
  Icon: LucideIcon
  label: string
  count?: number
  exact?: boolean
  needsServer?: boolean
}

const SideMenuSlot = createContext<{ target: HTMLElement | null; register: () => () => void } | null>(null)

// The library, downloads and settings layouts each bring their own menu. Rendering the frame once above them keeps it
// mounted when moving between those areas, so only the header and the items swap. Pages without a menu leave the frame
// empty, which hides it.
export const SideMenuHost: FC<{ children: ReactNode }> = ({ children }) => {
  const isDesktop = useBreakpoint("md")
  const collapsed = usePreferences(s => s.sideMenuCollapsed)
  const [target, setTarget] = useState<HTMLElement | null>(null)
  const [menus, setMenus] = useState(0)
  const register = useCallback(() => {
    setMenus(count => count + 1)
    return () => setMenus(count => count - 1)
  }, [])
  const slot = useMemo(() => ({ target, register }), [target, register])

  const ToggleIcon = collapsed ? PanelLeftOpenIcon : PanelLeftCloseIcon

  if (!isDesktop) return children

  return (
    <SideMenuSlot.Provider value={slot}>
      <div className="flex min-h-0 grow">
        <motion.aside
          initial={false}
          animate={{ width: collapsed ? "4rem" : "14rem" }}
          transition={{ type: "spring", stiffness: 500, damping: 35 }}
          className={cn(
            "bg-card my-3 ml-3 flex shrink-0 flex-col overflow-hidden rounded-xl p-2",
            menus === 0 && "hidden"
          )}
        >
          <div ref={setTarget} className="flex flex-col" />
          <div className="mt-auto flex flex-col gap-2 pt-2">
            <Button
              aria-label={collapsed ? "Expand menu" : "Collapse menu"}
              onPress={preferences.toggleSideMenu}
              className={cn(
                "text-muted-foreground hover:bg-muted hover:text-foreground focus-visible:bg-muted flex size-10 cursor-pointer items-center justify-center rounded-lg transition-colors outline-none",
                collapsed ? "mx-auto" : "ml-auto"
              )}
            >
              <ToggleIcon className="size-4 shrink-0" />
            </Button>
          </div>
        </motion.aside>
        {children}
      </div>
    </SideMenuSlot.Provider>
  )
}

export const SideMenu: FC<{
  header: (collapsed: boolean) => ReactNode
  items: SideMenuEntry[]
}> = ({ header, items }) => {
  const slot = useContext(SideMenuSlot)
  const collapsed = usePreferences(s => s.sideMenuCollapsed)
  const register = slot?.register

  useLayoutEffect(() => register?.(), [register])

  if (!slot?.target) return null

  return createPortal(
    <>
      {header(collapsed)}
      <ul className="mt-4 flex flex-col gap-1">
        {items.map(item => (
          <li key={item.label}>
            <NavItem {...item} collapsed={collapsed} />
          </li>
        ))}
      </ul>
    </>,
    slot.target
  )
}
