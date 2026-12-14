import {
  BookMarkedIcon,
  KeyRoundIcon,
  ListChecksIcon,
  LucideIcon,
  ScaleIcon,
  SlidersHorizontalIcon,
  UserIcon,
  UsersIcon,
} from "lucide-react"

export type NavEntry = { href: string; Icon: LucideIcon; label: string; needsServer?: boolean }

export const accountItem: NavEntry = { href: "/settings/account", Icon: UserIcon, label: "Account" }
export const appItem: NavEntry = { href: "/settings/app", Icon: SlidersHorizontalIcon, label: "App" }
export const userItems: NavEntry[] = [
  accountItem,
  appItem,
  { href: "/settings/tokens", Icon: KeyRoundIcon, label: "Access tokens", needsServer: true },
]
export const licensesItem: NavEntry = { href: "/settings/licenses", Icon: ScaleIcon, label: "Open source licenses" }
export const librariesItem: NavEntry = {
  href: "/settings/libraries",
  Icon: BookMarkedIcon,
  label: "Libraries",
  needsServer: true,
}
export const adminItems: NavEntry[] = [
  librariesItem,
  { href: "/settings/users", Icon: UsersIcon, label: "Users", needsServer: true },
  { href: "/settings/jobs", Icon: ListChecksIcon, label: "Jobs", needsServer: true },
]
export const adminPaths = adminItems.map(i => i.href)
