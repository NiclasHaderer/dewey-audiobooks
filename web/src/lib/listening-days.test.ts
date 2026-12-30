import { expect, test } from "vitest"
import { dayKey, formatListened, monthsSince, spanOfLastDays } from "./listening-days"

test.each([
  [new Date(2026, 11, 30, 14), 36, 366 + 365 + 364],
  [new Date(2026, 11, 31), 36, 366 + 365 + 365],
  [new Date(2027, 0, 1), 37, 366 + 365 + 365 + 1],
])("the months since 2024 end on %s and skip no day", (today, monthCount, dayCount) => {
  const months = monthsSince(2024, today)
  const days = months.flat().map(dayKey)
  expect(months).toHaveLength(monthCount)
  expect(new Set(days).size).toBe(dayCount)
  expect(days[0]).toBe("2024-01-01")
  expect(days[days.length - 1]).toBe(dayKey(today))
})

test.each([
  [90, "1 h 30 min"],
  [23 * 60 + 20, "23 h 20 min"],
  [23 * 60 + 50, "1 d"],
  [368 * 60 + 56, "15 d 9 h"],
])("%s minutes of listening read as %s", (minutes, text) => {
  expect(formatListened(minutes * 60_000)).toBe(text)
})

test("a day is named by its local date", () => {
  expect(dayKey(new Date(2026, 0, 5, 23, 59))).toBe("2026-01-05")
})

test("the last days include today", () => {
  expect(spanOfLastDays(1, new Date(2026, 11, 30, 23))).toEqual({ from: "2026-12-30" })
  expect(spanOfLastDays(7, new Date(2027, 0, 3))).toEqual({ from: "2026-12-28" })
})
