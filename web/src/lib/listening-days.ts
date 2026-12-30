const HOUR_MS = 3_600_000

export const WEEKS = 53

export const dayKey = (date: Date): string =>
  [date.getFullYear(), date.getMonth() + 1, date.getDate()].map(part => String(part).padStart(2, "0")).join("-")

const dayFormat = new Intl.DateTimeFormat(undefined, {
  weekday: "long",
  day: "numeric",
  month: "long",
  year: "numeric",
})

export const formatDay = (date: Date): string => dayFormat.format(date)

// Whole weeks from Monday on, the last of which ends today.
export const daysOfLastYear = (today: Date): Date[] => {
  const sinceMonday = (today.getDay() + 6) % 7
  const count = (WEEKS - 1) * 7 + sinceMonday + 1
  return Array.from(
    { length: count },
    (_, index) => new Date(today.getFullYear(), today.getMonth(), today.getDate() - (count - 1 - index))
  )
}

export const listeningLevel = (listenedMs: number): 0 | 1 | 2 | 3 | 4 => {
  if (listenedMs <= 0) return 0
  if (listenedMs < HOUR_MS / 2) return 1
  if (listenedMs < HOUR_MS) return 2
  return listenedMs < 2 * HOUR_MS ? 3 : 4
}
