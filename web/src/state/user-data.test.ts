import { afterEach, beforeEach, expect, test, vi } from "vitest"

const steps = vi.hoisted((): string[] => [])
const flushAll = vi.hoisted(() => vi.fn<() => Promise<void>>())

vi.mock("@dewey/client", () => ({
  publicApi: () => ({ logoutUser: () => Promise.resolve() }),
  useSession: { subscribe: () => () => {} },
}))
vi.mock("@dewey/client/offline", () => ({ forgetLastKnown: () => {} }))
vi.mock("@dewey/client/query-client", () => ({ queryClient: {} }))
vi.mock("@dewey/client/session", () => ({
  bearerHeader: (token: string) => token,
  storedLogin: () => ({ server: "", token: "token" }),
  storeLogin: () => steps.push("login dropped"),
}))
vi.mock("@dewey/downloads", () => ({
  bookDownloads: { reset: () => Promise.resolve(steps.push("positions deleted")) },
}))
vi.mock("@dewey/playback", () => ({ playback: {} }))
vi.mock("@dewey/runtime", () => ({
  runtime: {
    storage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
    clearCaches: () => Promise.resolve(),
    playStates: { flushAll },
  },
}))
vi.mock("@dewey/state/app-settings", () => ({ appSettings: { reset: () => {} } }))
vi.mock("@dewey/state/recent-searches", () => ({ recentSearches: { clear: () => {} } }))

const { logout } = await import("./user-data")

beforeEach(() => {
  steps.length = 0
  vi.useFakeTimers()
})

afterEach(() => vi.useRealTimers())

test("positions are sent before the login is dropped", async () => {
  flushAll.mockImplementation(() => {
    steps.push("positions sent")
    return Promise.resolve()
  })
  await logout()
  expect(steps).toEqual(["positions sent", "login dropped", "positions deleted"])
})

test("a server that never answers does not stop the logout", async () => {
  flushAll.mockReturnValue(new Promise(() => {}))
  const done = logout()
  await vi.advanceTimersByTimeAsync(5_000)
  await done
  expect(steps).toEqual(["login dropped", "positions deleted"])
})
