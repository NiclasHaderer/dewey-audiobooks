import { cn } from "cn"
/* eslint-disable @typescript-eslint/no-explicit-any */
import { createContext, ReactNode } from "react"
import { MetadataAgentID } from "@dewey/client"
import { Checkbox } from "@dewey/components/ui/checkbox"

export const matchKey = (id: MetadataAgentID) => `${id.provider}:${id.itemID}`

export const SelectedMatch = createContext<string | null>(null)

export const isEmpty = (value: unknown) =>
  value === null || value === undefined || value === "" || (Array.isArray(value) && value.length === 0)

const show = (value: any, side: Side, format?: (value: any, side: Side) => ReactNode): ReactNode => {
  if (isEmpty(value)) return <span className="text-muted-foreground">Empty</span>
  if (format) return format(value, side)
  if (Array.isArray(value)) return value.join(", ")
  if (typeof value === "string") return new DOMParser().parseFromString(value, "text/html").body.textContent
  return JSON.stringify(value)
}

type Side = "before" | "after"

export type MatchFormat<T> = { [K in keyof T]?: (value: T[K], side: Side) => ReactNode }

export const changedFields = <T extends Record<string, any>>(
  labels: Partial<Record<keyof T, string>>,
  before: T,
  after: T
) =>
  (Object.keys(labels) as (keyof T)[]).filter(field => JSON.stringify(before[field]) !== JSON.stringify(after[field]))

export function MatchReview<T extends Record<string, any>>({
  labels,
  before,
  after,
  provided,
  format = {},
  checked,
  onCheckedChange,
}: {
  labels: Partial<Record<keyof T, string>>
  before: T
  after: T
  provided: (keyof T)[]
  format?: MatchFormat<T>
  checked: (keyof T)[]
  onCheckedChange: (checked: (keyof T)[]) => void
}) {
  const changed = changedFields(labels, before, after)

  return (
    <div className="mb-4 rounded-lg border p-3">
      <p className="text-muted-foreground mb-3 text-sm">
        {changed.length === 0 ? "This match has nothing new" : "Pick what to take from this match"}
      </p>
      <div className="grid grid-cols-[auto_auto_minmax(0,1fr)_minmax(0,1fr)] items-start gap-x-3 gap-y-2 text-sm">
        <span />
        <span />
        <span className="text-muted-foreground text-xs">Before</span>
        <span className="text-muted-foreground text-xs">From match</span>
        {(Object.keys(labels) as (keyof T)[]).map(field =>
          changed.includes(field) ? (
            <label key={String(field)} className="contents cursor-pointer">
              <Checkbox
                aria-label={labels[field]}
                className="mt-0.5"
                isSelected={checked.includes(field)}
                onChange={on => onCheckedChange(on ? [...checked, field] : checked.filter(other => other !== field))}
              />
              <span className="font-medium">{labels[field]}</span>
              <span className={cn("text-muted-foreground", !format[field] && "line-clamp-2")}>
                {show(before[field], "before", format[field])}
              </span>
              <span className={cn(!format[field] && "line-clamp-2")}>{show(after[field], "after", format[field])}</span>
            </label>
          ) : (
            <div key={String(field)} className="text-muted-foreground contents">
              <span />
              <span>{labels[field]}</span>
              <span className={cn(!format[field] && "line-clamp-2")}>
                {show(before[field], "before", format[field])}
              </span>
              <span className="italic">{provided.includes(field) ? "Same" : "Not in match, kept as is"}</span>
            </div>
          )
        )}
      </div>
    </div>
  )
}
