import type { Book, LibrarySearchResult, UUID } from "@dewey/client"
import { bookDownloads } from "./book-downloads-actions"

// What a library looks like offline: only its downloaded books, and the authors, series, narrators and genres they
// belong to. Lists come back sorted ascending, the way the server sorts them.

// SQLite's NOCASE collation and lower() fold only ASCII letters, then compare UTF-8 bytes, which order like code points.
// localeCompare or UTF-16 code units would put accented titles and astral characters somewhere else than the server.
const foldAscii = (text: string) => text.replace(/[A-Z]/g, letter => letter.toLowerCase())

const byCodePoint = (a: string, b: string) => {
  const left = Array.from(a, char => char.codePointAt(0)!)
  const right = Array.from(b, char => char.codePointAt(0)!)
  for (let i = 0; i < Math.min(left.length, right.length); i++) if (left[i] !== right[i]) return left[i] - right[i]
  return left.length - right.length
}

const byText =
  <T>(text: (item: T) => string) =>
  (a: T, b: T) =>
    byCodePoint(foldAscii(text(a)), foldAscii(text(b)))

const newestFirst = <T extends { addedAt: string }>(items: T[]): T[] =>
  [...items].sort((a, b) => Date.parse(b.addedAt) - Date.parse(a.addedAt))

const uniqueById = <T extends { id: UUID }>(items: T[]): T[] => [
  ...new Map(items.map(item => [item.id, item])).values(),
]

// Without a library, everything downloaded, as the search across all libraries needs.
const content = async (libraryId?: UUID) => {
  const entries = await bookDownloads.downloaded(libraryId)
  return {
    books: entries.map(bookDownloads.localBook).sort(byText(book => book.title)),
    authors: uniqueById(entries.flatMap(entry => entry.authors)).sort(byText(author => author.name)),
    series: uniqueById(entries.flatMap(entry => entry.series)).sort(byText(series => series.title)),
  }
}

// Names that differ only in ASCII case are one group, shown under the spelling that sorts first byte-wise.
const byName = (namesOf: (book: Book) => string[]) => ({
  list: async (libraryId: UUID) => {
    const groups = new Map<string, { name: string; books: Set<UUID> }>()
    for (const book of (await content(libraryId)).books)
      for (const name of namesOf(book)) {
        const group = groups.get(foldAscii(name)) ?? { name, books: new Set<UUID>() }
        if (byCodePoint(name, group.name) < 0) group.name = name
        group.books.add(book.id)
        groups.set(foldAscii(name), group)
      }
    return [...groups.values()]
      .map(group => ({ name: group.name, bookCount: group.books.size }))
      .sort(byText(entry => entry.name))
  },
  get: async (libraryId: UUID, name: string) => {
    const books = (await content(libraryId)).books.filter(book =>
      namesOf(book).some(entry => foldAscii(entry) === foldAscii(name))
    )
    return books.length > 0 ? { name, books } : undefined
  },
})

const search = async (query: string): Promise<LibrarySearchResult> => {
  const needle = query.trim().toLowerCase()
  const matches = (value: string) => needle !== "" && value.toLowerCase().includes(needle)
  const { books, authors, series } = await content()
  return {
    books: books.filter(
      book =>
        matches(book.title) ||
        book.authors.some(author => matches(author.name)) ||
        book.narrators.some(matches) ||
        book.series.some(entry => matches(entry.title))
    ),
    authors: authors.filter(author => matches(author.name)),
    series: series.filter(entry => matches(entry.title)),
  }
}

export const offlineLibrary = {
  books: { list: async (libraryId: UUID) => (await content(libraryId)).books },
  authors: {
    list: async (libraryId: UUID) => (await content(libraryId)).authors,
    get: async (libraryId: UUID, id: UUID) => {
      const { books, authors, series } = await content(libraryId)
      const found = authors.find(author => author.id === id)
      if (!found) return undefined
      return {
        ...found,
        books: books.filter(book => book.authors.some(author => author.id === id)),
        series: series.filter(entry => entry.authors.some(author => author.id === id)),
      }
    },
  },
  series: {
    list: async (libraryId: UUID) => (await content(libraryId)).series,
    get: async (libraryId: UUID, id: UUID) => {
      const { books, series } = await content(libraryId)
      const found = series.find(entry => entry.id === id)
      if (!found) return undefined
      const indexIn = (book: Book) => book.series.find(entry => entry.id === id)?.index ?? Number.MAX_VALUE
      return {
        ...found,
        books: books.filter(book => book.series.some(entry => entry.id === id)).sort((a, b) => indexIn(a) - indexIn(b)),
      }
    },
  },
  recentlyAdded: async () => {
    const { books, authors, series } = await content()
    return { books: newestFirst(books), series: newestFirst(series), authors: newestFirst(authors) }
  },
  narrators: byName(book => book.narrators),
  genres: byName(book => book.genres),
  search,
}
