import type { OfflineBookFiles } from "../book-files"
import { inPageDownloader } from "./in-page-downloader"
import { opfsBookStorage } from "./opfs-book-storage"

export const webBookFiles: OfflineBookFiles = { ...inPageDownloader, ...opfsBookStorage }
