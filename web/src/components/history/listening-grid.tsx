import { cn } from "cn"
import { FC, KeyboardEvent, memo, useMemo, useState } from "react"
import { ListeningDay } from "@dewey/client"
import {
  dayKey,
  firstYearOf,
  formatDay,
  formatListened,
  listeningLevel,
  monthsSince,
  weekday,
} from "@dewey/lib/listening-days"

const LEVELS = ["bg-muted", "bg-primary/30", "bg-primary/55", "bg-primary/80", "bg-primary"]

const describe = (day: Date, listenedMs: number | undefined) =>
  `${listenedMs ? formatListened(listenedMs) : "Nothing"} on ${formatDay(day)}`

const Month: FC<{
  first: number
  days: number
  listenedMs: Map<string, number>
  selected: string | undefined
  focusable: string | undefined
}> = memo(({ first, days, listenedMs, selected, focusable }) => {
  const start = new Date(first)
  const january = start.getMonth() === 0
  const weeks = Math.ceil((weekday(start) + days) / 7)
  return (
    <div
      role="group"
      aria-label={start.toLocaleDateString(undefined, { month: "long", year: "numeric" })}
      className={cn(
        "grid min-w-7 grid-flow-col grid-rows-[--spacing(5)_repeat(7,var(--cell))] gap-1",
        january && "relative pl-7"
      )}
      style={{ gridTemplateColumns: `repeat(${weeks}, var(--cell))` }}
    >
      <div aria-hidden className="text-muted-foreground col-span-full text-xs whitespace-nowrap">
        {start.toLocaleDateString(undefined, { month: "short" })}
        {january ? (
          <span className="text-foreground absolute top-6 bottom-0 left-0 w-4 rotate-180 text-center text-sm leading-4 font-medium [writing-mode:vertical-rl]">
            {start.getFullYear()}
          </span>
        ) : null}
      </div>
      {Array.from({ length: days }, (_, index) => {
        const day = new Date(start.getFullYear(), start.getMonth(), index + 1)
        const key = dayKey(day)
        return (
          <button
            key={key}
            type="button"
            role="option"
            aria-selected={key === selected}
            aria-label={describe(day, listenedMs.get(key))}
            data-key={key}
            tabIndex={key === focusable ? 0 : -1}
            style={index === 0 ? { gridRowStart: weekday(day) + 2 } : undefined}
            className={cn(
              "focus-visible:ring-ring aria-selected:ring-foreground cursor-pointer rounded-[3px] outline-none focus-visible:ring-2 aria-selected:ring-2",
              LEVELS[listeningLevel(listenedMs.get(key) ?? 0)]
            )}
          />
        )
      })}
    </div>
  )
})

const keyOf = (target: EventTarget) => (target instanceof HTMLElement ? target.dataset.key : undefined)

const ARROWS: Record<string, number> = { ArrowLeft: -7, ArrowRight: 7, ArrowUp: -1, ArrowDown: 1 }

const moveFocus = (event: KeyboardEvent<HTMLElement>) => {
  const key = keyOf(event.target)
  const step = ARROWS[event.key]
  if (!key || !step || event.altKey || event.ctrlKey || event.metaKey) return
  event.preventDefault()
  const day = new Date(`${key}T00:00`)
  day.setDate(day.getDate() + step)
  event.currentTarget.querySelector<HTMLElement>(`[data-key="${dayKey(day)}"]`)?.focus()
}

// Years of days are a lot to render, so the months are memoized and only get the selected day if it is one of theirs.
const Months: FC<{
  firstYear: number
  listenedMs: Map<string, number>
  selected: string | undefined
  onSelect: (day: string | undefined) => void
  onHover: (day: string | undefined) => void
}> = memo(({ firstYear, listenedMs, selected, onSelect, onHover }) => {
  const today = new Date()
  const [focused, setFocused] = useState<string>()
  const focusable = focused ?? selected ?? dayKey(today)
  return (
    <div
      role="listbox"
      aria-label="Listening time per day"
      className="flex w-max gap-3"
      onClick={event => {
        const key = keyOf(event.target)
        if (key) onSelect(key === selected ? undefined : key)
      }}
      onKeyDown={moveFocus}
      onFocus={event => setFocused(keyOf(event.target))}
      onPointerOver={event => onHover(event.pointerType === "mouse" ? keyOf(event.target) : undefined)}
      onPointerLeave={() => onHover(undefined)}
    >
      {monthsSince(firstYear, today).map(([first, ...others]) => {
        const month = dayKey(first).slice(0, 7)
        return (
          <Month
            key={month}
            first={first.getTime()}
            days={others.length + 1}
            listenedMs={listenedMs}
            selected={selected?.startsWith(month) ? selected : undefined}
            focusable={focusable.startsWith(month) ? focusable : undefined}
          />
        )
      })}
    </div>
  )
})

export const ListeningGrid: FC<{
  listened: ListeningDay[]
  selected: string | undefined
  onSelect: (day: string | undefined) => void
}> = ({ listened, selected, onSelect }) => {
  const [hovered, setHovered] = useState<string>()

  const listenedMs = useMemo(() => new Map(listened.map(day => [day.date, day.listenedMs])), [listened])
  const firstYear = firstYearOf(listened)
  const totalMs = listened.reduce((sum, day) => sum + day.listenedMs, 0)
  const shown = hovered ?? selected

  return (
    <div className="flex flex-col gap-2 [--cell:--spacing(4)] md:[--cell:--spacing(3)]">
      {/* Right to left only so that it starts at today. */}
      <div dir="rtl" className="-mx-1 overflow-x-auto px-1 pb-2">
        <div dir="ltr" className="mr-auto w-max">
          <Months
            firstYear={firstYear}
            listenedMs={listenedMs}
            selected={selected}
            onSelect={onSelect}
            onHover={setHovered}
          />
        </div>
      </div>
      <div className="text-muted-foreground flex flex-wrap items-center justify-between gap-x-4 gap-y-1 text-xs">
        <span className="tabular-nums">
          {shown
            ? describe(new Date(`${shown}T00:00`), listenedMs.get(shown))
            : `${totalMs ? formatListened(totalMs) : "Nothing"} since ${firstYear}`}
        </span>
        <span aria-hidden className="flex items-center gap-1">
          Less
          {LEVELS.map(level => (
            <span key={level} className={cn("size-3 rounded-[3px]", level)} />
          ))}
          More
        </span>
      </div>
    </div>
  )
}
