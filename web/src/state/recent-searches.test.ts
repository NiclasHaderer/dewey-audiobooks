import { beforeEach, expect, test, vi } from "vitest"

const stored = vi.hoisted(() => new Map<string, string>())

vi.mock("@dewey/runtime", () => ({
  runtime: {
    storage: {
      getItem: (key: string) => stored.get(key) ?? null,
      setItem: (key: string, value: string) => void stored.set(key, value),
      removeItem: (key: string) => void stored.delete(key),
    },
  },
}))

const startApp = async () => {
  vi.resetModules()
  const { recentSearches, useRecentSearches } = await import("./recent-searches")
  return { ...recentSearches, queries: () => useRecentSearches.getState().queries }
}

beforeEach(() => stored.clear())

test("the latest search comes first and survives a restart", async () => {
  const searches = await startApp()
  searches.add("dune")
  searches.add(" sanderson ")

  expect((await startApp()).queries()).toEqual(["sanderson", "dune"])
})

test("searching again moves the search to the front", async () => {
  const searches = await startApp()
  searches.add("dune")
  searches.add("sanderson")
  searches.add("Dune")

  expect(searches.queries()).toEqual(["Dune", "sanderson"])
})

test("only the last eight searches are kept", async () => {
  const searches = await startApp()
  for (let i = 1; i <= 9; i++) searches.add(`search ${i}`)

  expect(searches.queries()).toHaveLength(8)
  expect(searches.queries()).not.toContain("search 1")
})

test("cleared searches stay gone after a restart", async () => {
  const searches = await startApp()
  searches.add("dune")
  searches.clear()

  expect((await startApp()).queries()).toEqual([])
})
