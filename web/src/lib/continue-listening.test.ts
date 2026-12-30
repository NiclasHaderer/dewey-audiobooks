import { expect, test } from "vitest"
import { continueListeningOptions } from "./continue-listening"

const values = (weeks: number) => continueListeningOptions(weeks).map(({ value }) => value)

test("a number of weeks that is not offered is listed in its place", () => {
  expect(values(8)).toEqual([2, 4, 8, 12, 26, 52])
  expect(values(3)).toEqual([2, 3, 4, 8, 12, 26, 52])
  expect(continueListeningOptions(1)[0]).toEqual({ value: 1, label: "1 week" })
})
