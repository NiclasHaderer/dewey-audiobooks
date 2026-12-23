import { beforeEach, expect, test, vi } from "vitest"
import type { BookRecord, OfflineBookFiles } from "../book-files"
import type { Host } from "../host"

class FakeFile {
  readonly kind = "file"
  content = new Blob()
  open = false

  getFile = () => Promise.resolve(this.content)

  createWritable() {
    this.open = true
    const chunks: Uint8Array<ArrayBuffer>[] = []
    return Promise.resolve(
      new WritableStream<Uint8Array<ArrayBuffer>>({
        write: chunk => void chunks.push(chunk),
        close: () => {
          this.content = new Blob(chunks)
          this.open = false
        },
        abort: () => {
          this.open = false
        },
      })
    )
  }
}

const notFound = () => new DOMException("No such entry", "NotFoundError")

class FakeFolder {
  readonly kind = "directory"
  readonly children = new Map<string, FakeFolder | FakeFile>()

  private child = <T extends FakeFolder | FakeFile>(name: string, create: boolean | undefined, make: () => T) => {
    if (!this.children.has(name)) {
      if (!create) return Promise.reject(notFound())
      this.children.set(name, make())
    }
    return Promise.resolve(this.children.get(name) as T)
  }

  getDirectoryHandle = (name: string, options?: { create?: boolean }) =>
    this.child(name, options?.create, () => new FakeFolder())

  getFileHandle = (name: string, options?: { create?: boolean }) =>
    this.child(name, options?.create, () => new FakeFile())

  entries = () => this.children.entries()

  hasOpenFile = (): boolean =>
    [...this.children.values()].some(child => (child instanceof FakeFile ? child.open : child.hasOpenFile()))

  // Like a browser, which refuses to remove a folder with content unless asked to, or while a file in it is still being
  // written.
  removeEntry = (name: string, options?: { recursive?: boolean }) => {
    const child = this.children.get(name)
    if (!child) return Promise.reject(notFound())
    if (child instanceof FakeFolder && child.children.size > 0 && !options?.recursive) {
      return Promise.reject(new DOMException("The folder is not empty", "InvalidModificationError"))
    }
    if (child instanceof FakeFolder && child.hasOpenFile()) {
      return Promise.reject(new DOMException("A file is open", "NoModificationAllowedError"))
    }
    this.children.delete(name)
    return Promise.resolve()
  }
}

const record = {
  book: {
    id: "book",
    title: "Kingdom of the Wicked",
    tracks: [
      { id: "first", trackNr: 1, title: "One", sizeBytes: 3 },
      { id: "second", trackNr: 2, title: "Two", sizeBytes: 3 },
    ],
  },
  authors: [],
  series: [],
} as unknown as BookRecord

const audio = () => new Response(new Uint8Array([1, 2, 3]))

let root: FakeFolder
let bookFiles: OfflineBookFiles
const answer = vi.fn<(url: string, signal: AbortSignal) => Response | Promise<Response>>()

const folders = async () => [...(await root.getDirectoryHandle("books", { create: true })).children.keys()]

beforeEach(async () => {
  root = new FakeFolder()
  answer.mockReset()
  vi.stubGlobal("FileSystemFileHandle", FakeFile)
  vi.stubGlobal("navigator", {
    storage: { getDirectory: () => Promise.resolve(root), persist: () => Promise.resolve(true) },
  })
  vi.resetModules()
  const { setHost } = await import("../host")
  setHost({
    server: {
      url: (path: string) => path,
      fetch: (url: string, init: { signal: AbortSignal }) => Promise.resolve(answer(url, init.signal)),
    },
  } as unknown as Host)
  bookFiles = (await import("./book-files")).webBookFiles
})

const download = (signal = new AbortController().signal) => bookFiles.download(record, () => undefined, signal)

test("a finished download can be loaded again", async () => {
  answer.mockImplementation(audio)

  const stored = await download()

  expect(await folders()).toEqual([stored.files.dir])
  expect(await bookFiles.load()).toEqual([stored])
})

test("a failed download leaves no files behind", async () => {
  answer.mockImplementation(url => (url.includes("second") ? new Response(null, { status: 500 }) : audio()))

  await expect(download()).rejects.toThrow("The server answered with 500")

  expect(await folders()).toEqual([])
})

test("a cancelled download leaves no files behind", async () => {
  const cancel = new AbortController()
  const second = Promise.withResolvers<void>()
  answer.mockImplementation((url, signal) => {
    if (!url.includes("second")) return audio()
    second.resolve()
    return new Response(
      new ReadableStream({
        start: controller => {
          controller.enqueue(new Uint8Array([1]))
          signal.addEventListener("abort", () => controller.error(signal.reason))
        },
      })
    )
  })

  const running = download(cancel.signal)
  await second.promise
  expect(await folders()).toHaveLength(1)
  cancel.abort()

  await expect(running).rejects.toThrow()
  expect(await folders()).toEqual([])
})
