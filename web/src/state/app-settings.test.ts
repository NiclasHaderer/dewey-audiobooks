import { beforeEach, expect, test, vi } from "vitest"

const updateAppSettings = vi.hoisted(() => vi.fn())

vi.mock("@dewey/runtime", () => ({
  runtime: { storage: { getItem: () => null, setItem: () => undefined, removeItem: () => undefined } },
}))
vi.mock("@dewey/client", () => ({
  Api: { updateAppSettings },
  isNetworkError: (error: unknown) => error instanceof TypeError,
}))

beforeEach(() => vi.resetModules())

test("settled waits until the server has a change made offline", async () => {
  const { appSettings } = await import("./app-settings")
  updateAppSettings.mockRejectedValue(new TypeError("offline"))
  await appSettings.change({ continueListeningWeeks: 2 })
  await appSettings.settled()

  updateAppSettings.mockClear()
  updateAppSettings.mockResolvedValue({ wholeBookProgress: false, continueListeningWeeks: 2 })
  await appSettings.settled()
  expect(updateAppSettings).toHaveBeenCalledExactlyOnceWith({ continueListeningWeeks: 2 })

  await appSettings.settled()
  expect(updateAppSettings).toHaveBeenCalledOnce()
})
