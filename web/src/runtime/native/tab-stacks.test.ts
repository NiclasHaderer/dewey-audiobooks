import { expect, test } from "vitest"
import { createTabStacks } from "./tab-stacks"

const BOOKS = "/libraries/one/books"
const BOOK = "/libraries/one/books/1/dune"
const AUTHOR = "/libraries/one/authors/2/frank-herbert"

const goBackToTheStart = (stacks: ReturnType<typeof createTabStacks>) => {
  const seen: string[] = []
  while (stacks.canGoBack()) {
    stacks.back()
    seen.push(stacks.current().url)
  }
  return seen
}

test("going back stays within the tab", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)
  stacks.openTab("you", "/you")
  stacks.navigate("/settings/app")

  expect(goBackToTheStart(stacks)).toEqual(["/you"])
  expect(stacks.tab()).toBe("you")
})

test("a tab opens again where it was left", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)
  const { id } = stacks.current()
  stacks.openTab("you", "/you")

  stacks.openTab("home", "/")

  expect(stacks.current()).toEqual({ id, url: BOOK })
  expect(goBackToTheStart(stacks)).toEqual(["/"])
})

test("tapping the open tab goes to its first page, and then reports that it is there", () => {
  const stacks = createTabStacks("/")
  const { id } = stacks.current()
  stacks.navigate(BOOK)
  stacks.navigate(AUTHOR)

  expect(stacks.openTab("home", "/")).toBe(false)
  expect(stacks.current()).toEqual({ id, url: "/" })
  expect(stacks.canGoBack()).toBe(false)
  expect(stacks.openTab("home", "/")).toBe(true)
})

test("a book stays in the tab it was opened from", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)

  expect(stacks.tab()).toBe("home")
})

test("the sections of a library replace each other", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOKS)
  expect(stacks.tab()).toBe("browse")

  stacks.navigate("/libraries/one/series")
  expect(stacks.canGoBack()).toBe(false)

  stacks.openTab("home", "/")
  stacks.openTab("browse", BOOKS)
  expect(stacks.current().url).toBe("/libraries/one/series")
})

test("a closed tab starts over", () => {
  const stacks = createTabStacks(BOOKS)
  stacks.navigate(BOOK)
  stacks.openTab("home", "/")
  stacks.closeTab("browse")

  stacks.openTab("browse", "/libraries/two/books")

  expect(stacks.current().url).toBe("/libraries/two/books")
  expect(stacks.canGoBack()).toBe(false)
})

test("tapping browse again leaves a library that is gone", () => {
  const stacks = createTabStacks(BOOKS)

  expect(stacks.openTab("browse", "/libraries/two/books")).toBe(false)
  expect(stacks.current().url).toBe("/libraries/two/books")
})

test("a page of another library leaves the browse tab alone", () => {
  const stacks = createTabStacks(BOOKS)
  stacks.navigate(BOOK)
  stacks.openTab("search", "/search")
  stacks.navigate("/libraries/two/books/9/other")

  stacks.openTab("browse", "/libraries/two/books")

  expect(stacks.current().url).toBe(BOOK)
})

test("swiping between first pages keeps both of them", () => {
  const stacks = createTabStacks("/")
  const { id } = stacks.current()
  stacks.navigate(BOOKS)
  stacks.navigate("/")

  expect(stacks.current()).toEqual({ id, url: "/" })
})

test("going back closes the player and shows the page under it", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)
  const { id } = stacks.current()
  stacks.navigate(`${BOOK}?player=open`)
  expect(stacks.current().id).toBe(id)

  expect(goBackToTheStart(stacks)).toEqual([BOOK, "/"])
})

test("a link in the player closes it for good", () => {
  const stacks = createTabStacks("/")
  stacks.navigate("/?player=open")
  stacks.navigate(AUTHOR)

  expect(goBackToTheStart(stacks)).toEqual(["/"])
})

test("closing a player that was open at the start does not show its page twice", () => {
  const stacks = createTabStacks(`${BOOK}?player=open`)
  stacks.navigate(BOOK, { replace: true })

  expect(stacks.current().url).toBe(BOOK)
  expect(goBackToTheStart(stacks)).toEqual(["/libraries"])
})

test("a page can get its final address while the player is open", () => {
  const stacks = createTabStacks("/")
  stacks.navigate("/libraries/one/books/1")
  stacks.navigate("/libraries/one/books/1?player=open")
  stacks.navigate(`${BOOK}?player=open`, { replace: true })

  expect(goBackToTheStart(stacks)).toEqual([BOOK, "/"])
})

test("a link in the player to the page under it only closes the player", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)
  stacks.navigate(`${BOOK}?player=open`)
  stacks.navigate(BOOK)

  expect(stacks.current().url).toBe(BOOK)
  expect(goBackToTheStart(stacks)).toEqual(["/"])
})

test("replacing a page keeps the pages before it", () => {
  const stacks = createTabStacks("/")
  stacks.navigate("/libraries/one/books/1")
  stacks.navigate(BOOK, { replace: true })

  expect(stacks.current().url).toBe(BOOK)
  expect(goBackToTheStart(stacks)).toEqual(["/"])
})

test("a search is still there after opening a result and another tab", () => {
  const stacks = createTabStacks("/")
  stacks.openTab("search", "/search")
  stacks.navigate("/search?q=dune", { replace: true })
  stacks.navigate(BOOK)
  stacks.openTab("home", "/")

  stacks.openTab("search", "/search")
  expect(goBackToTheStart(stacks)).toEqual(["/search?q=dune"])
})

test("logging in or out forgets the pages of before", () => {
  const stacks = createTabStacks("/")
  stacks.navigate(BOOK)
  stacks.navigate("/login")
  expect(stacks.tab()).toBeUndefined()
  expect(stacks.canGoBack()).toBe(false)

  stacks.navigate("/", { replace: true })
  expect(stacks.tab()).toBe("home")
  expect(stacks.canGoBack()).toBe(false)
})

test("going back from the registration returns to the login", () => {
  const stacks = createTabStacks("/login")
  stacks.navigate("/register")

  expect(goBackToTheStart(stacks)).toEqual(["/login"])
})
