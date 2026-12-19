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
import { href } from "@dewey/hrefs"

export type LibraryDestination = {
  href: string
  Icon: LucideIcon
  label: string
  exact?: boolean
}

const SECTIONS = [
  { section: "books", Icon: BookIcon, label: "Books" },
  { section: "series", Icon: LayersIcon, label: "Series" },
  { section: "authors", Icon: UsersIcon, label: "Authors" },
  { section: "narrators", Icon: MicIcon, label: "Narrators" },
  { section: "genres", Icon: TagsIcon, label: "Genres" },
] as const

export type LibrarySection = (typeof SECTIONS)[number]["section"]

export const isLibrarySection = (section: string | undefined): section is LibrarySection =>
  SECTIONS.some(entry => entry.section === section)

// Without a library (list still loading, or none exist) every link falls back to /libraries, which redirects once
// the list is known, so menus keep their final shape instead of growing in.
export const sectionHref = (libraryId: UUID | undefined, section: LibrarySection = "books") =>
  libraryId ? href(`/libraries/:libraryId/${section}`, { libraryId }) : href("/libraries")

export const libraryDestinations = (libraryId: UUID | undefined): LibraryDestination[] =>
  SECTIONS.map(({ section, Icon, label }) => ({ href: sectionHref(libraryId, section), Icon, label }))

export const isDestinationActive = ({ href, exact }: Pick<LibraryDestination, "href" | "exact">, pathname: string) =>
  exact ? pathname === href : pathname.startsWith(href)

export const homeDestination: LibraryDestination = { href: href("/"), Icon: HomeIcon, label: "Home", exact: true }

export const swipePages = (libraryId: UUID | undefined) =>
  libraryId ? [homeDestination.href, ...libraryDestinations(libraryId).map(destination => destination.href)] : []

export const downloadsDestination: LibraryDestination = {
  href: href("/downloads"),
  Icon: ArrowDownToLineIcon,
  label: "Downloads",
}
