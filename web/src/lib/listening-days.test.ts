import { expect, test } from "vitest"
import { dayKey, daysOfLastYear } from "./listening-days"

test.each([
  [new Date(2026, 11, 30), 367],
  [new Date(2026, 11, 28), 365],
  [new Date(2027, 0, 3), 371],
])("the year before %s starts on a Monday, ends that day and skips none", (today, count) => {
  const days = daysOfLastYear(today)
  expect(days[0].getDay()).toBe(1)
  expect(dayKey(days[days.length - 1])).toBe(dayKey(today))
  expect(new Set(days.map(dayKey)).size).toBe(count)
})

test("a day is named by its local date", () => {
  expect(dayKey(new Date(2026, 0, 5, 23, 59))).toBe("2026-01-05")
})
