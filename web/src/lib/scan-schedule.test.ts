import { expect, test } from "vitest"
import { toCron, toFields } from "./scan-schedule"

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

test("a time that is still empty gives an empty cron", () => {
  expect(toCron({ ...toFields("0 2 * * *"), time: "" })).toBe("")
})
