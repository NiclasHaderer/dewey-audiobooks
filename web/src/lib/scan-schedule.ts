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

/** Null turns the schedule off. A time or cron that is still empty gives an empty cron, which is never valid. */
export const toCron = ({ type, time, day, cron }: ScheduleFields): string | null => {
  if (type === "off") return null
  if (type === "custom") return cron.trim()
  if (time === "") return ""
  const [hour, minute] = time.split(":").map(Number)
  return `${minute} ${hour} * * ${type === "daily" ? "*" : day}`
}

/** Asks again right after the next run has started, and at least every minute, because a timeout cannot wait for weeks. */
export const nextScanRefetchInterval = (nextScanAt: string | null | undefined, now: number) => {
  if (!nextScanAt) return false
  const wait = new Date(nextScanAt).getTime() - now
  // A run in the past means the server cannot be reached or its clock is behind, and asking faster helps with neither
  return wait > 0 ? Math.min(wait + 1000, 60_000) : 60_000
}
