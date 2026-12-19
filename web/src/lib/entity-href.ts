import { MatchableEntity, UUID } from "@dewey/client"
import { href } from "@dewey/hrefs"

export const ENTITIES = {
  BOOK: { type: "books", label: "Book" },
  AUTHOR: { type: "authors", label: "Author" },
  SERIES: { type: "series", label: "Series" },
} as const satisfies Record<MatchableEntity, { type: string; label: string }>

export type EntityType = (typeof ENTITIES)[MatchableEntity]["type"]

const slugify = (title: string) =>
  title
    .normalize("NFKD")
    .replace(/\p{M}/gu, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")

const ROUTES = {
  books: {
    view: (libraryId, id, slug) => href("/libraries/:libraryId/books/:bookId/:slug?", { libraryId, bookId: id, slug }),
    edit: (libraryId, id) => href("/edit/:libraryId/books/:bookId", { libraryId, bookId: id }),
  },
  authors: {
    view: (libraryId, id, slug) =>
      href("/libraries/:libraryId/authors/:authorId/:slug?", { libraryId, authorId: id, slug }),
    edit: (libraryId, id) => href("/edit/:libraryId/authors/:authorId", { libraryId, authorId: id }),
  },
  series: {
    view: (libraryId, id, slug) =>
      href("/libraries/:libraryId/series/:seriesId/:slug?", { libraryId, seriesId: id, slug }),
    edit: (libraryId, id) => href("/edit/:libraryId/series/:seriesId", { libraryId, seriesId: id }),
  },
} satisfies Record<
  EntityType,
  { view: (libraryId: UUID, id: UUID, slug?: string) => string; edit: (libraryId: UUID, id: UUID) => string }
>

// Routing only reads the id, the slug is for people reading the URL.
export const entityHref = (type: EntityType, libraryId: UUID, id: UUID, title?: string) =>
  ROUTES[type].view(libraryId, id, (title && slugify(title)) || undefined)

export const entityEditHref = (type: EntityType, libraryId: UUID, id: UUID) => ROUTES[type].edit(libraryId, id)
