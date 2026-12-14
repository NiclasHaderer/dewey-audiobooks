import { MatchableEntity, UUID } from "@dewey/client"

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

// Routing only reads the id, the slug is for people reading the URL.
export const entityHref = (type: EntityType, libraryId: UUID, id: UUID, title?: string) => {
  const slug = title && slugify(title)
  return `/libraries/${libraryId}/${type}/${id}${slug ? `/${slug}` : ""}`
}

export const entityEditHref = (type: EntityType, libraryId: UUID, id: UUID) => `/edit/${libraryId}/${type}/${id}`
