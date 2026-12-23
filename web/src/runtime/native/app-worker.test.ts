import { beforeEach, expect, test, vi } from "vitest"
import { setHost } from "../host"
import type { Host } from "../host"
import { registerAppWorker } from "./app-worker"

class FakeWorker extends EventTarget {
  state = "installing"

  become(state: string) {
    this.state = state
    this.dispatchEvent(new Event("statechange"))
  }
}

class FakeContainer extends EventTarget {
  controller: FakeWorker | null = null
  installing: FakeWorker | null = new FakeWorker()
  register = vi.fn(() => Promise.resolve({ installing: this.installing }))

  takeOver() {
    this.controller = this.installing
    this.dispatchEvent(new Event("controllerchange"))
  }
}

let container: FakeContainer

beforeEach(() => {
  container = new FakeContainer()
  vi.stubGlobal("navigator", { serviceWorker: container })
  setHost({ server: { onSessionChange: () => () => undefined } } as unknown as Host)
})

const start = () => {
  const started = vi.fn()
  void registerAppWorker().then(started)
  return started
}

test("the first start waits until the worker can load covers", async () => {
  const started = start()
  await new Promise(resolve => setTimeout(resolve))
  container.installing?.become("installed")
  await new Promise(resolve => setTimeout(resolve))
  expect(started).not.toHaveBeenCalled()

  container.takeOver()

  await vi.waitFor(() => expect(started).toHaveBeenCalled())
})

test("a later start does not wait for a new worker", async () => {
  container.controller = new FakeWorker()

  const started = start()

  await vi.waitFor(() => expect(started).toHaveBeenCalled())
})

test("the app starts without covers when the worker fails to install", async () => {
  const started = start()
  await new Promise(resolve => setTimeout(resolve))

  container.installing?.become("redundant")

  await vi.waitFor(() => expect(started).toHaveBeenCalled())
})

test("the app starts without covers when the worker runs but does not take over the page", async () => {
  const started = start()
  await new Promise(resolve => setTimeout(resolve))

  container.installing?.become("activated")

  await vi.waitFor(() => expect(started).toHaveBeenCalled())
})

test("the app starts without covers when the worker cannot be registered", async () => {
  container.register.mockRejectedValue(new Error("not allowed"))

  const started = start()

  await vi.waitFor(() => expect(started).toHaveBeenCalled())
})
