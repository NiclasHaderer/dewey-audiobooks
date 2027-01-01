import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { renderToStaticMarkup } from "react-dom/server"
import { expect, test, vi } from "vitest"
import { Router } from "wouter"
import { queries } from "@dewey/queries/query-definitions"
import { Home } from "./home"

vi.hoisted(() =>
  vi.stubGlobal("window", {
    addEventListener: () => undefined,
    matchMedia: () => ({ matches: false }),
  })
)
vi.mock("@dewey/client/server-reachability", () => ({ noteServerReached: () => undefined }))
vi.mock("@dewey/hooks/online-status", () => ({
  isOnline: () => true,
  subscribeOnline: () => () => undefined,
  useOnline: () => true,
}))
vi.mock("@dewey/runtime", () => ({
  runtime: {
    storage: { getItem: () => null, setItem: () => undefined, removeItem: () => undefined },
    navigation: {},
  },
}))

const shown = (client = new QueryClient()) =>
  renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <Router ssrPath="/">
        <Home />
      </Router>
    </QueryClientProvider>
  )

test("the page shows its rows while the server has not answered yet", () => {
  const page = shown()
  for (const row of ["Continue listening", "Recently added", "New series", "New authors"]) expect(page).toContain(row)
  expect(page).toContain('data-slot="skeleton"')
})

test("a row without anything in it goes away once the server answered", () => {
  const client = new QueryClient()
  client.setQueryData(queries.continueListening.queryKey, [])
  expect(shown(client)).not.toContain("Continue listening")
})

test("a saved list without libraries does not send the user away before the server answered", () => {
  const client = new QueryClient()
  client.setQueryData(queries.libraries.queryKey, [], { updatedAt: 0 })
  expect(shown(client)).toContain("Recently added")
})
