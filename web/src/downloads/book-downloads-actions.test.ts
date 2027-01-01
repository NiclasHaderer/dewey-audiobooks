import { beforeEach, expect, test, vi } from "vitest"
import type { UUID } from "@dewey/client"
import { DeweyApiError } from "@dewey/client/api-error"
import { bookDownloads } from "./book-downloads-actions"
import { replaceEntry } from "./download-entries"

const { flush, getBook } = vi.hoisted(() => ({ flush: vi.fn(), getBook: vi.fn() }))

vi.mock("@dewey/runtime", () => ({
  runtime: {
    bookFiles: { running: () => Promise.resolve([]), load: () => Promise.resolve([]), save: () => Promise.resolve() },
    playStates: { flush },
  },
}))
vi.mock("@dewey/client", async () => ({ ...(await import("@dewey/client/api-error")), Api: { getBook } }))

const id = "00000000-0000-4000-8000-000000000001" as UUID
const ref = { id, libraryId: id }
const downloaded = { ...ref, title: "Downloaded", tracks: [], cover: null }
const onServer = { ...downloaded, title: "On the server" }

beforeEach(() => {
  flush.mockReset()
  getBook.mockReset().mockResolvedValue(onServer)
  replaceEntry({ state: "ready", book: downloaded } as unknown as Parameters<typeof replaceEntry>[0])
})

test("a position the server refuses does not keep a book from opening", async () => {
  flush.mockRejectedValue(new Error("The server answered 500"))
  expect((await bookDownloads.fetchBook(ref)).title).toBe("On the server")
})

test("a downloaded book opens without asking a server that just could not be reached", async () => {
  flush.mockRejectedValue(new DeweyApiError({ success: false, error: "You are offline" }))
  expect((await bookDownloads.fetchBook(ref)).title).toBe("Downloaded")
  expect(getBook).not.toHaveBeenCalled()
})
