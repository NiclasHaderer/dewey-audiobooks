import { cn } from "cn"
import { SettingsIcon } from "lucide-react"
import { FC, ReactNode, useEffect } from "react"
import { useLocation } from "wouter"
import { CollapsibleLabel } from "@dewey/components/menu/collapsible-label"
import { adminItems, adminPaths, licensesItem, userItems } from "@dewey/components/menu/settings-nav"
import { SideMenu } from "@dewey/components/menu/side-menu"
import { SectionLayout, SettingsUserContext } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { href } from "@dewey/hrefs"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const SettingsLayout: FC<{ children: ReactNode }> = ({ children }) => (
  <QueryView query={useCurrentUser()}>
    {user => (
      <SettingsUserContext.Provider value={user}>
        <UserSettingsLayout isAdmin={user.permissions.isAdmin}>{children}</UserSettingsLayout>
      </SettingsUserContext.Provider>
    )}
  </QueryView>
)

const UserSettingsLayout: FC<{ isAdmin: boolean; children: ReactNode }> = ({ isAdmin, children }) => {
  const isDesktop = useBreakpoint("md")
  const [pathname, navigate] = useLocation()
  const { isFetching } = useCurrentUser()

  // Account is available to everyone; the admin sections are not. Bounce a
  // non-admin who lands on an admin-only path back to their account page. Not
  // before the server answered, because the saved user can be out of date.
  useEffect(() => {
    if (!isAdmin && !isFetching && adminPaths.some(p => pathname.startsWith(p)))
      navigate(href("/settings/account"), { replace: true })
  }, [isAdmin, isFetching, pathname, navigate])

  const navItems = isAdmin ? [...userItems, ...adminItems] : userItems

  return (
    <SectionLayout
      aside={
        isDesktop && (
          <SideMenu
            items={[...navItems, licensesItem]}
            header={collapsed => (
              <div className={cn("flex h-12 items-center gap-3 pl-4", collapsed ? "pr-0" : "pr-3")}>
                <SettingsIcon className="text-muted-foreground size-4 shrink-0" />
                <CollapsibleLabel collapsed={collapsed}>
                  <span className="truncate text-sm font-medium">Settings</span>
                </CollapsibleLabel>
              </div>
            )}
          />
        )
      }
    >
      {children}
    </SectionLayout>
  )
}
