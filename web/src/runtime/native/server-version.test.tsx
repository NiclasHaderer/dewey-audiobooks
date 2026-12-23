import { renderToStaticMarkup } from "react-dom/server"
import { toast } from "sonner"
import { beforeEach, expect, test, vi } from "vitest"
import { setHost } from "../host"
import type { Host } from "../host"
import { checkServerVersion } from "./server-version"

vi.mock("sonner", () => ({ toast: { custom: vi.fn(), dismiss: vi.fn() } }))
vi.mock("@dewey/release", () => ({ RELEASE: "v1.2.3" }))

const shown = vi.mocked(toast.custom)

const checkAgainst = async (answer: { version: string; release?: string }) => {
  const getApiVersion = vi.fn(() => Promise.resolve(answer))
  setHost({
    server: {
      origin: () => "http://server",
      apiVersion: "0.0.9",
      getApiVersion,
      onSessionChange: () => () => undefined,
    },
  } as unknown as Host)
  checkServerVersion()
  await vi.waitFor(() => expect(getApiVersion).toHaveBeenCalled())
  await Promise.resolve()
}

const warning = () => renderToStaticMarkup(shown.mock.calls[0][0](1))

beforeEach(() => void shown.mockReset())

test("a server with the same API version needs no warning", async () => {
  await checkAgainst({ version: "0.0.9", release: "v1.3.0" })

  expect(shown).not.toHaveBeenCalled()
})

test("a newer server asks to update the app", async () => {
  await checkAgainst({ version: "0.0.10", release: "v1.3.0" })

  expect(warning()).toContain("Update the app")
  expect(warning()).toContain("This app is v1.2.3, but your server is v1.3.0.")
})

test("an older server asks to update the server", async () => {
  await checkAgainst({ version: "0.0.8", release: "v1.1.0" })

  expect(warning()).toContain("Update the server")
})

test("logging in checks the server again", async () => {
  const getApiVersion = vi.fn(() => Promise.resolve({ version: "0.0.10", release: "v1.3.0" }))
  const onSessionChange = vi.fn()
  let origin = ""
  setHost({
    server: { origin: () => origin, apiVersion: "0.0.9", getApiVersion, onSessionChange },
  } as unknown as Host)
  checkServerVersion()
  expect(getApiVersion).not.toHaveBeenCalled()

  origin = "http://server"
  const [sessionChanged] = onSessionChange.mock.calls[0] as [(session: object, previous: object) => void]
  sessionChanged({ loggedIn: true }, { loggedIn: false })

  await vi.waitFor(() => expect(shown).toHaveBeenCalled())
})

test("a new warning replaces the one before", async () => {
  await checkAgainst({ version: "0.0.8", release: "v1.1.0" })
  await checkAgainst({ version: "0.0.10", release: "v1.3.0" })

  const [first, second] = shown.mock.calls.map(([, options]) => options?.id)
  expect(first).toBeDefined()
  expect(second).toBe(first)
})

test("a server that does not know its release is still named", async () => {
  await checkAgainst({ version: "0.0.8" })

  expect(warning()).toContain("Update the server")
  expect(warning()).not.toContain("undefined")
})
