import {
  ArrowDownToLineIcon,
  BookIcon,
  LayersIcon,
  HomeIcon,
  LucideIcon,
  MicIcon,
  TagsIcon,
  UsersIcon,
} from "lucide-react"
import { UUID } from "@dewey/client"

export type LibraryDestination = {
  href: string
  Icon: LucideIcon
  label: string
  exact?: boolean
}

// Without a library (list still loading, or none exist) every link falls back to /libraries, which redirects once
// the list is known, so menus keep their final shape instead of growing in.
export const libraryDestinations = (libraryId: UUID | undefined): LibraryDestination[] => {
  const href = (path: string) => (libraryId ? `/libraries/${libraryId}${path}` : "/libraries")
  return [
    { href: href("/books"), Icon: BookIcon, label: "Books" },
    { href: href("/series"), Icon: LayersIcon, label: "Series" },
    { href: href("/authors"), Icon: UsersIcon, label: "Authors" },
    { href: href("/narrators"), Icon: MicIcon, label: "Narrators" },
    { href: href("/genres"), Icon: TagsIcon, label: "Genres" },
  ]
}

// Switching keeps the section, but not the book or author open in it, which belongs to the old library
export const switchLibraryHref = (libraryId: UUID, pathname: string) => {
  const section = /^\/libraries\/[^/]+(\/[^/]+)/.exec(pathname)?.[1] ?? "/books"
  return `/libraries/${libraryId}${section}`
}

export const isDestinationActive = ({ href, exact }: Pick<LibraryDestination, "href" | "exact">, pathname: string) =>
  exact ? pathname === href : pathname.startsWith(href)

export const homeDestination: LibraryDestination = { href: "/", Icon: HomeIcon, label: "Home", exact: true }

export const swipePages = (libraryId: UUID | undefined) =>
  libraryId ? [homeDestination.href, ...libraryDestinations(libraryId).map(destination => destination.href)] : []

export const downloadsDestination: LibraryDestination = {
  href: "/downloads",
  Icon: ArrowDownToLineIcon,
  label: "Downloads",
}
