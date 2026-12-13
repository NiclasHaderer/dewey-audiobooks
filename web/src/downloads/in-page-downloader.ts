import { authorizationHeader, DeweyApiError, renewedAuthorizationHeader, unwrap } from "@dewey/client"
import { booksDir, writeFile } from "./book-folder"
import type { BookDownloader } from "./offline-book-files"
import { opfsBookStorage, planDownload, writing } from "./opfs-book-storage"

const PROGRESS_STEP = 0.01

const downloadFile = async (
  dir: FileSystemDirectoryHandle,
  name: string,
  url: string,
  onChunk: (bytes: number) => void,
  signal: AbortSignal
): Promise<void> => {
  const fetchWith = (authorization: string) => fetch(url, { headers: { Authorization: authorization }, signal })
  let response = await fetchWith(await unwrap(authorizationHeader()))
  if (response.status === 401) {
    await response.body?.cancel()
    response = await fetchWith(await unwrap(renewedAuthorizationHeader()))
  }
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

export const inPageDownloader: BookDownloader = {
  supported: true,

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
      for (const { name, url } of files) await downloadFile(folder, name, url, count, signal)
      await opfsBookStorage.save(stored)
      return stored
    })
  },

  running: () => Promise.resolve([]),

  cancelAll: async () => {},
}
