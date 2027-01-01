import type { Book } from "./book"
import type { ListeningSession } from "./listening-session"

export interface ListeningHistoryEntry {
  book: Book | null
  session: ListeningSession
}
