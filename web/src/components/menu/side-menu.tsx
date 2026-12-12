import { cn } from "cn"
import { LucideIcon, PanelLeftCloseIcon, PanelLeftOpenIcon } from "lucide-react"
import { motion } from "motion/react"
import { FC, ReactNode } from "react"
import { Button } from "react-aria-components"
import { NavItem } from "@dewey/components/menu/nav-item"
import { preferences, usePreferences } from "@dewey/state/preferences"

export type SideMenuEntry = {
  href: string
  Icon: LucideIcon
  label: string
  count?: number
  exact?: boolean
  needsServer?: boolean
}

export const SideMenu: FC<{
  header: (collapsed: boolean) => ReactNode
  items: SideMenuEntry[]
  className?: string
}> = ({ header, items, className }) => {
  const collapsed = usePreferences(s => s.sideMenuCollapsed)

  const ToggleIcon = collapsed ? PanelLeftOpenIcon : PanelLeftCloseIcon

  return (
    <motion.aside
      initial={false}
      animate={{ width: collapsed ? "4rem" : "14rem" }}
      transition={{ type: "spring", stiffness: 500, damping: 35 }}
      className={cn("bg-card my-3 ml-3 flex shrink-0 flex-col overflow-hidden rounded-xl p-2", className)}
    >
      {header(collapsed)}

      <ul className="mt-4 flex flex-col gap-1">
        {items.map(item => (
          <li key={item.label}>
            <NavItem {...item} collapsed={collapsed} />
          </li>
        ))}
      </ul>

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
  )
}
