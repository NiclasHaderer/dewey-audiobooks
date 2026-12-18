import type { Author } from "./author"
import type { Book } from "./book"
import type { Series } from "./series"

export interface HomeFeed {
  nextInSeries: Array<Book>
  recentAuthors: Array<Author>
  recentBooks: Array<Book>
  recentSeries: Array<Series>
}
