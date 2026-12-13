import type { Book, LibrarySearchResult, UUID } from "@dewey/client"
import { bookDownloads } from "./book-downloads-actions"

// What a library looks like offline: only its downloaded books, and the authors, series, narrators and genres they
// belong to. Lists come back sorted ascending, the way the server sorts them.

const byText =
  <T>(text: (item: T) => string) =>
  (a: T, b: T) =>
    text(a).localeCompare(text(b))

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

const byName = (namesOf: (book: Book) => string[]) => ({
  list: async (libraryId: UUID) => {
    const counts = new Map<string, number>()
    for (const book of (await content(libraryId)).books)
      for (const name of namesOf(book)) counts.set(name, (counts.get(name) ?? 0) + 1)
    return [...counts].map(([name, bookCount]) => ({ name, bookCount })).sort(byText(entry => entry.name))
  },
  get: async (libraryId: UUID, name: string) => {
    const books = (await content(libraryId)).books.filter(book => namesOf(book).includes(name))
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
  narrators: byName(book => book.narrators),
  genres: byName(book => book.genres),
  search,
}
