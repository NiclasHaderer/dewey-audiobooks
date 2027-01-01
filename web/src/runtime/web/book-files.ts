import type { OfflineBookFiles } from "../book-files"
import { inPageDownloader } from "./in-page-downloader"
import { opfsBookStorage } from "./opfs-book-storage"
import { unsentPositions } from "./unsent-positions"

export const webBookFiles: OfflineBookFiles = {
  ...inPageDownloader,
  ...opfsBookStorage,

  load: async () => {
    const [books] = await Promise.all([opfsBookStorage.load(), unsentPositions.load()])
    return books.map(stored => ({ ...stored, unsynced: unsentPositions.get(stored.book.id)?.progress }))
  },

  clearAll: async () => {
    await Promise.all([opfsBookStorage.clearAll(), unsentPositions.clear()])
  },
}
