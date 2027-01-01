import { beforeEach, expect, test, vi } from "vitest"
import type { BookRecord, OfflineBookFiles } from "../book-files"
import type { Host } from "../host"
import { FakeFile, FakeFolder } from "./fake-folder"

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
