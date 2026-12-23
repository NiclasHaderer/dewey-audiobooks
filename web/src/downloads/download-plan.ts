import type { Track, UUID } from "@dewey/client"
import { coverPath, trackPath } from "@dewey/client/media-paths"
import type { BookRecord, FileToFetch, PlannedDownload, StoredBook } from "@dewey/runtime/offline-book-files"
import { slug } from "@dewey/utils/utils"

// The Android player finds a downloaded track or cover by the id at the end of its file name.
const nameFor = (label: string, id: UUID) => `${slug(label)}--${id}`

const trackFileName = (track: Track) => nameFor(`${String(track.trackNr).padStart(2, "0")} ${track.title}`, track.id)

export const planFiles = (record: BookRecord, serverUrl: (path: string) => string): PlannedDownload => {
  const { book, authors } = record
  const image = (label: string, id: UUID, size: number) => ({
    id,
    name: nameFor(label, id),
    url: serverUrl(coverPath(id)),
    size,
  })
  // The server sends an image's size whenever it sends its id.
  const files: FileToFetch[] = [
    ...(book.coverID ? [image("cover", book.coverID, book.coverSizeBytes!)] : []),
    ...authors.flatMap(({ name, imageID, imageSizeBytes }) => (imageID ? [image(name, imageID, imageSizeBytes!)] : [])),
    ...book.tracks.map(track => ({
      id: track.id,
      name: trackFileName(track),
      url: serverUrl(trackPath(track.id)),
      size: track.sizeBytes,
    })),
  ]
  // A cancelled background download clears its folder only once the worker gets to it, which can be after the book
  // was downloaded again, so each attempt writes a folder of its own, which also names its background fetch.
  const stored: StoredBook = {
    ...record,
    files: {
      dir: `${nameFor(book.title, book.id)}--${crypto.randomUUID()}`,
      names: Object.fromEntries(files.map(({ id, name }) => [id, name])),
    },
  }
  return { stored, files, total: files.reduce((sum, { size }) => sum + size, 0) }
}
