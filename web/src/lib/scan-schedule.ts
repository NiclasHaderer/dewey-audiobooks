import { JobSchedule } from "@dewey/client"
import { formatDateTime } from "@dewey/utils/utils"

export const nextScan = ({ nextScanAt }: JobSchedule): string =>
  nextScanAt ? `Next ${formatDateTime(nextScanAt)}` : "Not on a schedule"

export const WEEKDAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"] as const

export type ScheduleType = "off" | "daily" | "weekly" | "custom"

// Holds the fields of every type, so switching between them keeps what was picked
export interface ScheduleFields {
  type: ScheduleType
  time: string
  day: number
  cron: string
}

const SIMPLE_CRON = /^(\d{1,2}) (\d{1,2}) \* \* (\*|[0-7])$/

const DEFAULTS: ScheduleFields = { type: "off", time: "04:00", day: 1, cron: "0 4 * * *" }

export const toFields = (cron: string | null): ScheduleFields => {
  if (cron === null) return DEFAULTS
  const match = SIMPLE_CRON.exec(cron)
  if (!match) return { ...DEFAULTS, type: "custom", cron }
  const [, minute, hour, day] = match
  const fields = { ...DEFAULTS, cron, time: `${hour.padStart(2, "0")}:${minute.padStart(2, "0")}` }
  // Cron counts Sunday as both 0 and 7
  return day === "*" ? { ...fields, type: "daily" } : { ...fields, type: "weekly", day: Number(day) % 7 }
}

/** Null turns the schedule off. A time that is still empty gives an empty cron, which the server refuses. */
export const toCron = ({ type, time, day, cron }: ScheduleFields): string | null => {
  if (type === "off") return null
  if (type === "custom") return cron.trim()
  if (time === "") return ""
  const [hour, minute] = time.split(":").map(Number)
  return `${minute} ${hour} * * ${type === "daily" ? "*" : day}`
}
