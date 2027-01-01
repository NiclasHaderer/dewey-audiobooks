import type { OfflineBookFiles } from "../book-files"
import { inPageDownloader } from "./in-page-downloader"
import { opfsBookStorage } from "./opfs-book-storage"
import { unsentPositions } from "./unsent-positions"

export const webBookFiles: OfflineBookFiles = {
  ...inPageDownloader,
  ...opfsBookStorage,

  load: async () =>
    (await opfsBookStorage.load()).map(stored => ({
      ...stored,
      unsynced: unsentPositions.get(stored.book.id)?.progress,
    })),

  clearAll: async () => {
    await Promise.all([opfsBookStorage.clearAll(), unsentPositions.clear()])
  },
}
