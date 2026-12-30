import { beforeEach, expect, test, vi } from "vitest"
import type { Navigation } from "../navigation"
import { closeOnBack, connectBackButton } from "./back-button"

const app = vi.hoisted(() => ({
  addListener: vi.fn<(event: string, listener: () => void) => void>(),
  toggleBackButtonHandler: vi.fn(),
  minimizeApp: vi.fn(),
}))

vi.mock("@capacitor/app", () => ({ App: app }))

const back = vi.fn()
const canGoBack = vi.fn(() => true)

const pressBack = () => app.addListener.mock.calls[0][1]()

beforeEach(async () => {
  vi.clearAllMocks()
  canGoBack.mockReturnValue(true)
  await connectBackButton({ canGoBack, back } as unknown as Navigation)
})

test("back closes what was opened last, and only then leaves the page", () => {
  const closed: string[] = []
  const open = (name: string) => {
    const forget = closeOnBack(() => {
      closed.push(name)
      forget()
    })
  }
  open("dialog")
  open("list in the dialog")

  pressBack()
  expect(closed).toEqual(["list in the dialog"])
  pressBack()
  expect(closed).toEqual(["list in the dialog", "dialog"])
  expect(back).not.toHaveBeenCalled()

  pressBack()
  expect(back).toHaveBeenCalledOnce()
})

test("back does not close what the user has closed already", () => {
  const close = vi.fn()
  closeOnBack(close)()

  pressBack()
  expect(close).not.toHaveBeenCalled()
  expect(back).toHaveBeenCalledOnce()
})

test("back on the first page moves the app to the background", () => {
  canGoBack.mockReturnValue(false)

  pressBack()
  expect(app.minimizeApp).toHaveBeenCalledOnce()
  expect(back).not.toHaveBeenCalled()
})
