import { expect, test } from "vitest"
import routes from "./routes.tsx?raw"

const LIBRARY = "11111111-1111-4111-8111-111111111111"
const BOOK = "22222222-2222-4222-8222-222222222222"

const layoutPattern = (layout: string) => {
  const [before] = routes.split(`<${layout} {...params}>`)
  const pattern = [...before.matchAll(/path=\{\s*\/(\^.*\$)\/\s*\}/g)].at(-1)![1]
  return new RegExp(pattern)
}

test.each(["", "/books", `/books/${BOOK}`, `/books/${BOOK}/dune`])(
  "the library layout matches %j with nothing but its own parameters",
  page => {
    expect({ ...layoutPattern("LibraryLayout").exec(`/libraries/${LIBRARY}${page}`)?.groups }).toEqual({
      libraryId: LIBRARY,
    })
  }
)

test("a layout does not match a path none of its pages has", () => {
  expect(layoutPattern("LibraryLayout").test(`/libraries/${LIBRARY}/unknown`)).toBe(false)
})
