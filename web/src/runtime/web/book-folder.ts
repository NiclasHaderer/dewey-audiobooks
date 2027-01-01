export const BOOKS_DIR = "books"
export const RECORD = "book.json"
export const RECORD_COPY = "book.json.copy"

export const supported =
  typeof navigator !== "undefined" &&
  typeof navigator.storage?.getDirectory === "function" &&
  typeof FileSystemFileHandle !== "undefined" &&
  "createWritable" in FileSystemFileHandle.prototype

export const isNotFound = (error: unknown) => error instanceof DOMException && error.name === "NotFoundError"

export const booksDir = (create: boolean) =>
  navigator.storage.getDirectory().then(root => root.getDirectoryHandle(BOOKS_DIR, { create }))

export const writeFile = async (dir: FileSystemDirectoryHandle, name: string, body: ReadableStream<Uint8Array>) => {
  const writable = await dir.getFileHandle(name, { create: true }).then(file => file.createWritable())
  await body.pipeTo(writable)
}

// Written twice, copy first, so a write cut off halfway always leaves one whole version to load.
export const writeRecord = async (dir: FileSystemDirectoryHandle, record: unknown) => {
  const text = JSON.stringify(record)
  for (const name of [RECORD_COPY, RECORD]) await writeFile(dir, name, new Blob([text]).stream())
}
