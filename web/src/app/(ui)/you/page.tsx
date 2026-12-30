import { cn } from "cn"
import { ChevronRightIcon, LogOutIcon, UserIcon } from "lucide-react"
import { FC } from "react"
import { useOnlineOnlyNav } from "@dewey/components/generic/online-only"
import { Link } from "@dewey/components/link.tsx"
import { MobileTopBar } from "@dewey/components/menu/mobile-top-bar"
import { accountItem, adminItems, licensesItem, NavEntry, userItems } from "@dewey/components/menu/settings-nav"
import { Avatar, AvatarFallback } from "@dewey/components/ui/avatar"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { href } from "@dewey/hrefs"
import { rowInteraction } from "@dewey/lib/interaction-styles"
import { useCurrentUser } from "@dewey/queries/current-user-queries"

const EntryRow: FC<NavEntry> = ({ href, Icon, label, needsServer }) => {
  const offline = useOnlineOnlyNav({ href, needsServer })
  return (
    <li>
      <Link
        href={href}
        onClick={offline.onClick}
        className={cn(rowInteraction, "-mx-2 flex h-14 items-center gap-3 px-2", offline.offlineClass)}
      >
        <Icon aria-hidden className="text-muted-foreground size-5 shrink-0" />
        <span className="text-sm font-medium">{label}</span>
        <ChevronRightIcon aria-hidden className="text-muted-foreground ml-auto size-4" />
      </Link>
    </li>
  )
}

export const YouOutlet = () => {
  const { data: user } = useCurrentUser()
  usePageTitle("You")

  const isAdmin = user?.permissions?.isAdmin ?? false
  const entries = [...userItems.filter(item => item !== accountItem), ...(isAdmin ? adminItems : [])]

  return (
    <div className="mx-auto flex min-h-full w-full max-w-3xl flex-col px-5 pb-4 md:pt-4">
      <MobileTopBar className="md:hidden" />

      <Link
        href={accountItem.href}
        className={cn(
          rowInteraction,
          "my-3 flex max-w-full flex-col items-center gap-2 self-center px-6 py-3 text-center"
        )}
      >
        <Avatar className="size-16">
          <AvatarFallback className="text-xl font-medium">
            {user?.username ? user.username.charAt(0).toUpperCase() : <UserIcon className="size-6" />}
          </AvatarFallback>
        </Avatar>
        <div className="max-w-full min-w-0">
          <div className="relative truncate px-5 text-lg font-semibold">
            {user?.username ?? accountItem.label}
            <ChevronRightIcon aria-hidden className="text-muted-foreground absolute inset-y-0 right-0 my-auto size-4" />
          </div>
          <div className="text-muted-foreground text-sm">{isAdmin ? "Admin" : "User"}</div>
        </div>
      </Link>

      <ul className="divide-border divide-y">
        {entries.map(entry => (
          <EntryRow key={entry.href} {...entry} />
        ))}
        <li>
          <Link
            href={href("/logout")}
            className={cn(rowInteraction, "text-destructive -mx-2 flex h-14 items-center gap-3 px-2")}
          >
            <LogOutIcon aria-hidden className="size-5 shrink-0" />
            <span className="text-sm font-medium">Log out</span>
          </Link>
        </li>
      </ul>

      <Link
        href={licensesItem.href}
        className={cn(rowInteraction, "text-muted-foreground -mx-2 mt-auto flex h-14 items-center gap-3 px-2")}
      >
        <span className="text-sm">{licensesItem.label}</span>
      </Link>
    </div>
  )
}
