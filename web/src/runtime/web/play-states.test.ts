import { afterEach, beforeEach, expect, test, vi } from "vitest"
import type { ListeningSession, ProgressUpdate, UUID } from "@dewey/client"
import type { Host } from "../host"
import { FakeFile, FakeFolder } from "./fake-folder"

const id = "00000000-0000-4000-8000-000000000001" as UUID
const other = "00000000-0000-4000-8000-000000000002" as UUID
const book = { id, libraryId: id }

const session = (name: string, listenedMs: number) => ({ id: name, listenedMs }) as unknown as ListeningSession

const setBookProgress = vi.fn<(ref: { id: UUID }, update: ProgressUpdate) => Promise<void>>()

let root: FakeFolder
let apiError: typeof import("@dewey/client/api-error")
let stored: () => Promise<void>

const openPage = async () => {
  vi.resetModules()
  const { setHost } = await import("../host")
  setHost({
    server: { setBookProgress },
    library: { refreshPlayState: () => Promise.resolve() },
  } as unknown as Host)
  apiError = await import("@dewey/client/api-error")
  const { unsentPositions } = await import("./unsent-positions")
  stored = unsentPositions.load
  await stored()
  return {
    playStates: (await import("./play-states")).webPlayStates,
    bookFiles: (await import("./book-files")).webBookFiles,
    entries: await import("@dewey/downloads/download-entries"),
  }
}

const offline = () => new apiError.DeweyApiError({ success: false, error: "You are offline" })

const files = async () => [...(await root.getDirectoryHandle("positions", { create: true })).children.keys()]

beforeEach(() => {
  root = new FakeFolder()
  setBookProgress.mockReset()
  vi.stubGlobal("FileSystemFileHandle", FakeFile)
  vi.stubGlobal("navigator", { storage: { getDirectory: () => Promise.resolve(root) } })
})

// Waits for file changes that would otherwise land in the folder of the next test
afterEach(() => stored())

test("everything listened to offline is sent once the server can be reached", async () => {
  const { playStates, entries } = await openPage()
  entries.replaceEntry({ state: "ready", book } as unknown as Parameters<typeof entries.replaceEntry>[0])
  setBookProgress.mockImplementation(() => Promise.reject(offline()))
  expect(await playStates.setPosition(book, 1_000, [session("a", 1_000)])).toBe("kept")
  await playStates.setPosition(book, 2_000, [session("a", 2_000)])
  await playStates.setPosition(book, 90_000, [session("b", 5_000)])
  expect(entries.readyEntry(id)?.unsynced?.positionMs).toBe(90_000)

  setBookProgress.mockReset().mockResolvedValue()
  await playStates.flush(book)

  const [, sent] = setBookProgress.mock.calls[0]
  expect(sent.positionMs).toBe(90_000)
  expect(sent.sessions).toEqual([session("a", 2_000), session("b", 5_000)])
  expect(entries.readyEntry(id)?.unsynced).toBeUndefined()
})

test("a position outlives the page without a download, and is sent by the next one", async () => {
  const first = await openPage()
  setBookProgress.mockImplementation(() => Promise.reject(offline()))
  await first.playStates.setPosition(book, 5_000)
  await stored()
  expect(await files()).toEqual([`${id}.json`])

  const second = await openPage()
  setBookProgress.mockReset().mockResolvedValue()
  await second.playStates.flushAll()

  expect(setBookProgress.mock.calls.map(([, { positionMs }]) => positionMs)).toEqual([5_000])
  await vi.waitFor(async () => expect(await files()).toEqual([]))
})

test("a position asked for twice at once is sent once", async () => {
  const { playStates } = await openPage()
  setBookProgress.mockImplementation(() => Promise.reject(offline()))
  await playStates.setPosition(book, 1_000)

  setBookProgress.mockReset().mockResolvedValue()
  await Promise.all([playStates.flushAll(), playStates.flush(book)])

  expect(setBookProgress).toHaveBeenCalledTimes(1)
})

test("a newer position stays when an older one arrives late", async () => {
  const { playStates } = await openPage()
  let arrive = () => {}
  setBookProgress.mockImplementationOnce(() => new Promise(resolve => (arrive = resolve)))
  const first = playStates.setPosition(book, 1_000)
  setBookProgress.mockImplementationOnce(() => Promise.reject(offline()))
  await playStates.setPosition(book, 2_000)
  arrive()
  await first

  setBookProgress.mockResolvedValue()
  await playStates.flushAll()

  expect(setBookProgress.mock.calls.map(([, { positionMs }]) => positionMs)).toEqual([1_000, 2_000, 2_000])
})

test("a logout that cannot delete the positions fails, so it is tried again", async () => {
  const { bookFiles } = await openPage()
  const folder = await root.getDirectoryHandle("positions", { create: true })
  const file = await folder.getFileHandle(`${id}.json`, { create: true })
  file.open = true

  await expect(bookFiles.clearAll()).rejects.toThrow("A file is open")
})

test("a position the server refuses does not hold up the others", async () => {
  const { playStates } = await openPage()
  setBookProgress.mockImplementation(() => Promise.reject(offline()))
  await playStates.setPosition(book, 1_000)
  await playStates.setPosition({ id: other, libraryId: id }, 2_000)

  setBookProgress
    .mockReset()
    .mockImplementation(ref => (ref.id === id ? Promise.reject(new Error("Refused")) : Promise.resolve()))
  await playStates.flushAll()

  await vi.waitFor(async () => expect(await files()).toEqual([`${id}.json`]))
})

test("a logout leaves no position behind", async () => {
  const { playStates, bookFiles } = await openPage()
  setBookProgress.mockImplementation(() => Promise.reject(offline()))
  await playStates.setPosition(book, 1_000)

  await bookFiles.clearAll()

  expect(await files()).toEqual([])
})
