import { DeweyApiError } from "@dewey/client/api-error"
import type { OfflineBookFiles } from "../book-files"
import { host } from "../host"
import { booksDir, writeFile } from "./book-folder"
import { opfsBookStorage, planDownload, writing } from "./opfs-book-storage"

const PROGRESS_STEP = 0.01

const downloadFile = async (
  dir: FileSystemDirectoryHandle,
  name: string,
  url: string,
  onChunk: (bytes: number) => void,
  signal: AbortSignal
): Promise<void> => {
  const response = await host().server.fetch(url, { signal })
  if (response.status === 401) throw new DeweyApiError({ success: false, error: "Session expired", status: 401 })
  if (!response.ok || !response.body) throw new Error(`The server answered with ${response.status}`)

  const counted = new TransformStream<Uint8Array, Uint8Array>({
    transform: (chunk, controller) => {
      onChunk(chunk.byteLength)
      controller.enqueue(chunk)
    },
  })
  await writeFile(dir, name, response.body.pipeThrough(counted))
}

export const inPageDownloader: Pick<OfflineBookFiles, "download" | "running"> = {
  download: async (record, onProgress, signal) => {
    const { stored, files, total } = await planDownload(record)
    return writing(stored.files.dir, async () => {
      const folder = await booksDir(true).then(books => books.getDirectoryHandle(stored.files.dir, { create: true }))
      let downloaded = 0
      let reported = 0
      const count = (bytes: number) => {
        downloaded += bytes
        const fraction = total > 0 ? Math.min(1, downloaded / total) : 0
        if (fraction - reported < PROGRESS_STEP) return
        reported = fraction
        onProgress(fraction)
      }
      try {
        for (const { name, url } of files) await downloadFile(folder, name, url, count, signal)
        await opfsBookStorage.save(stored)
      } catch (error) {
        await opfsBookStorage.remove(stored.files)
        throw error
      }
      return stored
    })
  },

  running: () => Promise.resolve([]),
}
