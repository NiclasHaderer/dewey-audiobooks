import type { UUID } from "@dewey/client/generated/models"

export const toBase64 = (file: File) =>
  new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.readAsDataURL(file)
    // eslint-disable-next-line @typescript-eslint/no-base-to-string
    reader.onload = () => resolve(reader.result!.toString())
    reader.onerror = reject
  })

export const isUUID = (uuidString: string): uuidString is UUID => {
  return /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i.test(uuidString)
}

// A "YYYY-MM-DD" date has no time zone. new Date() would read it as UTC midnight, which is the day before west of UTC.
export const parseDate = (date: string): Date => {
  const [year, month, day] = date.split("-").map(Number)
  return new Date(year, month - 1, day)
}

// The "YYYY-MM-DD" that parseDate reads
export const dayKey = (date: Date): string =>
  [date.getFullYear(), date.getMonth() + 1, date.getDate()].map(part => String(part).padStart(2, "0")).join("-")

export const formatDate = (date: string) => {
  return parseDate(date).toLocaleDateString(undefined, {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  })
}

const dayFormat = new Intl.DateTimeFormat(undefined, {
  weekday: "long",
  day: "numeric",
  month: "long",
  year: "numeric",
})

export const formatDay = (date: Date): string => dayFormat.format(date)

export const apiErrorMessage = (error: string | object): string => {
  if (typeof error === "string") return error
  if (error && typeof error === "object" && "error" in error && typeof error.error === "string") return error.error
  return "Something went wrong"
}

export const notNullIsh = <T>(p: T | null | undefined): p is T => p !== null && p !== undefined

export const fromFormNumber = (value?: string | null): number | null => {
  return value ? Number(value) : null
}

export const fromFormDate = (date?: string | null): string | null => date || null

export const toRealURL = (baseUrl: string): string => {
  if (baseUrl.startsWith("/")) {
    return `${location.protocol}//${location.host}${baseUrl}`
  }
  return baseUrl
}

export const unique = <T>(list?: T[]): T[] => {
  return [...new Set(list)]
}

export const moved = <T>(list: readonly T[], from: number, to: number): T[] => {
  const rest = list.toSpliced(from, 1)
  return rest.toSpliced(to, 0, list[from])
}

export const pluralize = (count: number, singular: string, plural = `${singular}s`): string => {
  return `${count} ${count === 1 ? singular : plural}`
}

const gigabytes = new Intl.NumberFormat(undefined, {
  style: "unit",
  unit: "gigabyte",
  unitDisplay: "short",
  maximumFractionDigits: 1,
})

export const formatGigabytes = (bytes: number): string => gigabytes.format(bytes / 1e9)

const relative = new Intl.RelativeTimeFormat(undefined, { numeric: "auto" })

const RELATIVE_UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ["day", 86400],
  ["hour", 3600],
  ["minute", 60],
]

export const timeAgo = (iso: string): string => {
  const seconds = (new Date(iso).getTime() - Date.now()) / 1000
  const [unit, size] = RELATIVE_UNITS.find(([, size]) => Math.abs(seconds) >= size) ?? ["second", 1]
  return unit === "second" ? "just now" : relative.format(Math.round(seconds / size), unit)
}

export const formatDateTime = (iso: string): string =>
  new Date(iso).toLocaleString(undefined, {
    weekday: "short",
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  })

export const formatTime = (iso: string): string =>
  new Date(iso).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })

export const formatDuration = (from: string, to: string): string => {
  const ms = new Date(to).getTime() - new Date(from).getTime()
  if (ms < 1000) return `${ms} ms`
  if (ms < 60_000) return `${(ms / 1000).toFixed(1)} s`
  return `${Math.floor(ms / 60_000)} min ${Math.round((ms % 60_000) / 1000)} s`
}

export const slug = (label: string): string =>
  label
    .toLowerCase()
    .replace(/[^\p{Letter}\p{Number}]+/gu, "-")
    .slice(0, 60)
    .replace(/^-+|-+$/g, "") || "untitled"

export const withoutSearchParam = (path: string, search: string, name: string): string => {
  const params = new URLSearchParams(search)
  params.delete(name)
  const rest = params.toString()
  return rest ? `${path}?${rest}` : path
}
