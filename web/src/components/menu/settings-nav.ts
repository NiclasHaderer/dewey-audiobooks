import {
  HistoryIcon,
  KeyRoundIcon,
  LibraryIcon,
  ListChecksIcon,
  LucideIcon,
  ScaleIcon,
  ServerIcon,
  SlidersHorizontalIcon,
  UserIcon,
  UsersIcon,
} from "lucide-react"
import { href } from "@dewey/hrefs"

export type NavEntry = { href: string; Icon: LucideIcon; label: string; needsServer?: boolean }

export const accountItem: NavEntry = { href: href("/settings/account"), Icon: UserIcon, label: "Account" }
export const appItem: NavEntry = { href: href("/settings/app"), Icon: SlidersHorizontalIcon, label: "App" }
export const userItems: NavEntry[] = [
  accountItem,
  { href: href("/settings/history"), Icon: HistoryIcon, label: "Listening", needsServer: true },
  appItem,
  { href: href("/settings/tokens"), Icon: KeyRoundIcon, label: "Access tokens", needsServer: true },
]
export const licensesItem: NavEntry = {
  href: href("/settings/licenses"),
  Icon: ScaleIcon,
  label: "Open source licenses",
}
export const librariesItem: NavEntry = {
  href: href("/settings/libraries"),
  Icon: LibraryIcon,
  label: "Libraries",
  needsServer: true,
}
export const adminItems: NavEntry[] = [
  librariesItem,
  { href: href("/settings/users"), Icon: UsersIcon, label: "Users", needsServer: true },
  { href: href("/settings/jobs"), Icon: ListChecksIcon, label: "Jobs", needsServer: true },
  { href: href("/settings/server"), Icon: ServerIcon, label: "Server", needsServer: true },
]
export const adminPaths = adminItems.map(i => i.href)
