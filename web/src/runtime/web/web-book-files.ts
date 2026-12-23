import type { OfflineBookFiles } from "../offline-book-files"
import { backgroundDownloader } from "./background-downloads"
import { inPageDownloader } from "./in-page-downloader"
import { opfsBookStorage } from "./opfs-book-storage"

// In order of preference. The in-page downloader is always supported, so one is always found.
const downloader = [backgroundDownloader, inPageDownloader].find(({ supported }) => supported)!

// Whether downloads work at all is the storage's call, so its supported wins.
export const webBookFiles: OfflineBookFiles = {
  ...downloader,
  ...opfsBookStorage,
  // A background fetch still running would write its book back into the cleared folder.
  clearAll: async () => {
    await downloader.cancelAll()
    await opfsBookStorage.clearAll()
  },
}
