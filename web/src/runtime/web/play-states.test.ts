import { beforeEach, expect, test, vi } from "vitest"
import type { ListeningSession, ProgressUpdate, UUID } from "@dewey/client"
import { readyEntry, replaceEntry } from "@dewey/downloads/download-entries"
import { type Host, setHost } from "../host"
import { webPlayStates } from "./play-states"

vi.mock("./book-files", () => ({ webBookFiles: { save: () => Promise.resolve() } }))

const id = "00000000-0000-4000-8000-000000000001" as UUID
const book = { id, libraryId: id }

const session = (name: string, listenedMs: number) => ({ id: name, listenedMs }) as unknown as ListeningSession

const setBookProgress = vi.fn<(ref: unknown, update: ProgressUpdate) => Promise<void>>()

beforeEach(() => {
  setBookProgress.mockReset()
  setHost({ server: { setBookProgress } } as unknown as Host)
  replaceEntry({ state: "ready", book } as unknown as Parameters<typeof replaceEntry>[0])
})

test("everything listened to offline is sent once the server can be reached", async () => {
  setBookProgress.mockRejectedValue(new Error("offline"))
  expect(await webPlayStates.setPosition(book, 1_000, [session("a", 1_000)])).toBe("kept")
  await webPlayStates.setPosition(book, 2_000, [session("a", 2_000)])
  await webPlayStates.setPosition(book, 90_000, [session("b", 5_000)])

  setBookProgress.mockReset().mockResolvedValue()
  await webPlayStates.flush(book)

  const [, sent] = setBookProgress.mock.calls[0]
  expect(sent.positionMs).toBe(90_000)
  expect(sent.sessions).toEqual([session("a", 2_000), session("b", 5_000)])
  expect(readyEntry(id)?.unsynced).toBeUndefined()
})
