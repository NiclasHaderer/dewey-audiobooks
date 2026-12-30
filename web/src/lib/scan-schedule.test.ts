import { expect, test } from "vitest"
import { nextScanRefetchInterval, toCron, toFields } from "./scan-schedule"

test.each([
  ["0 2 * * *", { type: "daily", time: "02:00" }],
  ["30 14 * * 1", { type: "weekly", time: "14:30", day: 1 }],
  ["*/5 * * * *", { type: "custom", cron: "*/5 * * * *" }],
  ["0 2 1 * *", { type: "custom", cron: "0 2 1 * *" }],
  [null, { type: "off" }],
])("%s is shown as what it means and saved unchanged", (cron, fields) => {
  expect(toFields(cron)).toMatchObject(fields)
  expect(toCron(toFields(cron))).toBe(cron)
})

test("both of cron's numbers for Sunday are Sunday", () => {
  expect(toFields("0 2 * * 0").day).toBe(0)
  expect(toFields("0 2 * * 7").day).toBe(0)
})

test("a time that is still empty is no valid cron", () => {
  expect(toCron({ ...toFields("0 2 * * *"), time: "" })).toBe("")
})

test.each([
  ["just after a run that is close", 10_000, 11_000],
  ["every minute while the run is far away", 3_600_000, 60_000],
  ["every minute when the run is in the past", -5_000, 60_000],
])("asks for the next run %s", (_, startsIn, interval) => {
  const now = Date.parse("2026-06-15T12:00:00Z")
  expect(nextScanRefetchInterval(new Date(now + startsIn).toISOString(), now)).toBe(interval)
})

test("without a schedule there is nothing to ask for", () => {
  expect(nextScanRefetchInterval(null, 0)).toBe(false)
})
