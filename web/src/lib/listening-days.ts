import { toRuntime } from "@dewey/components/track/track-time-format"

const HOUR_MS = 3_600_000

// Monday is 0
export const weekday = (date: Date): number => (date.getDay() + 6) % 7

export const formatListened = (listenedMs: number): string => {
  const hours = Math.round(listenedMs / HOUR_MS)
  if (hours < 24) return toRuntime(listenedMs / 1000)
  return hours % 24 ? `${Math.floor(hours / 24)} d ${hours % 24} h` : `${hours / 24} d`
}

export const dayKey = (date: Date): string =>
  [date.getFullYear(), date.getMonth() + 1, date.getDate()].map(part => String(part).padStart(2, "0")).join("-")

const dayFormat = new Intl.DateTimeFormat(undefined, {
  weekday: "long",
  day: "numeric",
  month: "long",
  year: "numeric",
})

export const formatDay = (date: Date): string => dayFormat.format(date)

export type DaySpan = { from?: string; to?: string }

export const spanOfLastDays = (count: number, today: Date): DaySpan => ({
  from: dayKey(new Date(today.getFullYear(), today.getMonth(), today.getDate() - count + 1)),
})

export const spanOfYear = (year: number): DaySpan => ({ from: `${year}-01-01`, to: `${year}-12-31` })

export const firstYearOf = (days: { date: string }[]): number =>
  Math.min(new Date().getFullYear(), ...days.map(({ date }) => Number(date.slice(0, 4))))

export const monthsSince = (year: number, today: Date): Date[][] =>
  Array.from({ length: (today.getFullYear() - year) * 12 + today.getMonth() + 1 }, (_, month) => {
    const lastDay = new Date(year, month + 1, 0)
    const count = lastDay < today ? lastDay.getDate() : today.getDate()
    return Array.from({ length: count }, (_, day) => new Date(year, month, day + 1))
  })

export const listeningLevel = (listenedMs: number): 0 | 1 | 2 | 3 | 4 => {
  if (listenedMs <= 0) return 0
  if (listenedMs < HOUR_MS / 2) return 1
  if (listenedMs < HOUR_MS) return 2
  return listenedMs < 2 * HOUR_MS ? 3 : 4
}
