import { cn } from "cn"
import { ChevronDownIcon, LogOutIcon, UserIcon, SettingsIcon } from "lucide-react"
import { FC, memo } from "react"
import { Button, MenuTrigger } from "react-aria-components"
import { menuItem } from "@dewey/components/generic/resource-actions"
import { Logo } from "@dewey/components/icons/logo"
import { Link } from "@dewey/components/link.tsx"
import { LibrarySearch } from "@dewey/components/menu/library-search"
import { accountItem, appItem } from "@dewey/components/menu/settings-nav"
import { Avatar, AvatarFallback } from "@dewey/components/ui/avatar"
import { DropdownMenu, DropdownMenuItem, DropdownMenuSeparator } from "@dewey/components/ui/dropdown-menu"
import { useOpenUntilBack } from "@dewey/hooks/use-close-on-back"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { href } from "@dewey/hrefs"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

export const AppBar: FC = memo(() => {
  const isDesktop = useBreakpoint("md")
  if (!isDesktop) return null
  return (
    <div className="bg-card mx-3 mt-3 flex h-16 min-h-16 shrink-0 items-center rounded-xl pr-3">
      <LogoLink className="h-16" />
      <LibrarySearch />
      <AccountMenu />
    </div>
  )
})

const LogoLink: FC<{ className?: string }> = ({ className }) => (
  <Link
    href={href("/")}
    className={cn(
      "focus-visible:bg-accent flex w-16 shrink-0 items-center justify-center rounded-l-xl px-1 transition-colors outline-none",
      className
    )}
    aria-label="Dewey home"
  >
    <Logo className="size-full object-contain" />
  </Link>
)

const AccountMenu: FC = () => {
  const { data: user } = useCurrentUser()
  const initial = user?.username ? user.username.charAt(0).toUpperCase() : <UserIcon className="h-5 w-5" />

  return (
    <MenuTrigger {...useOpenUntilBack()}>
      <Button
        id="user-account-menu"
        className="group bg-popover hover:bg-accent focus-visible:bg-accent flex h-12 cursor-pointer items-center gap-1.5 rounded-full p-1 transition-colors outline-none sm:pr-3"
      >
        <Avatar size="lg">
          <AvatarFallback>{initial}</AvatarFallback>
        </Avatar>
        <ChevronDownIcon className="text-muted-foreground h-4 w-4 transition-transform duration-200 group-aria-expanded:rotate-180" />
      </Button>
      <DropdownMenu placement="bottom end" className="w-64">
        <DropdownMenuItem
          className="gap-3 px-2.5 py-2"
          href={accountItem.href}
          textValue={user?.username ?? accountItem.label}
        >
          <Avatar size="lg">
            <AvatarFallback>{initial}</AvatarFallback>
          </Avatar>
          <span className="flex min-w-0 flex-col">
            <span className="truncate text-sm font-medium">{user?.username}</span>
            <span className="text-muted-foreground text-xs">
              {user?.permissions?.isAdmin ? "Administrator" : "Member"}
            </span>
          </span>
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem className={menuItem} href={appItem.href}>
          <SettingsIcon className="size-5" />
          Settings
        </DropdownMenuItem>
        <DropdownMenuSeparator />
        <DropdownMenuItem variant="destructive" className={menuItem} href={href("/logout")}>
          <LogOutIcon className="size-5" />
          Log out
        </DropdownMenuItem>
      </DropdownMenu>
    </MenuTrigger>
  )
}
