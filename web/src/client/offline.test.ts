import { QueryClient, QueryObserver, queryOptions } from "@tanstack/react-query"
import { beforeEach, expect, test, vi } from "vitest"
import { DeweyApiError } from "./api-error"
import { lastKnown } from "./offline"

const storage = vi.hoisted(() => new Map<string, string>())
vi.mock("@dewey/runtime", () => ({
  runtime: {
    storage: {
      getItem: (key: string) => storage.get(key) ?? null,
      setItem: (key: string, value: string) => void storage.set(key, value),
    },
  },
}))

beforeEach(() => storage.clear())

// What a page shows right after the app started.
const start = (fetch: () => Promise<string[]>, offline?: () => string[]) => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 60_000 } } })
  const observer = new QueryObserver(
    client,
    queryOptions({ queryKey: ["libraries"], ...lastKnown("libraries", fetch, offline), meta: { action: "load" } })
  )
  observer.subscribe(() => undefined)
  return () => observer.getCurrentResult().data
}

const answers = (value: string[]) => () => Promise.resolve(value)
const silent = () => new Promise<string[]>(() => undefined)
const unreachable = () => Promise.reject(new DeweyApiError({ success: false, error: "Failed to fetch" }))

test("the server's answer replaces the last one", async () => {
  const first = start(answers(["Fantasy"]))
  await vi.waitFor(() => expect(first()).toEqual(["Fantasy"]))

  const second = start(answers(["Fantasy", "Crime"]))
  await vi.waitFor(() => expect(second()).toEqual(["Fantasy", "Crime"]))
  expect(start(silent)()).toEqual(["Fantasy", "Crime"])
})

test("a request that failed can have its own offline answer", async () => {
  const first = start(answers(["Fantasy"]))
  await vi.waitFor(() => expect(first()).toEqual(["Fantasy"]))

  const second = start(unreachable, () => [])
  await vi.waitFor(() => expect(second()).toEqual([]))
})
