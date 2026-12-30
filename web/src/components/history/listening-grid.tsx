import { cn } from "cn"
import { FC, memo, useMemo, useState } from "react"
import { Header, ListBox, ListBoxItem, ListBoxSection } from "react-aria-components"
import { ListeningDay } from "@dewey/client"
import { dayKey, formatDay, formatListened, listeningLevel, monthsSince, weekday } from "@dewey/lib/listening-days"

const LEVELS = ["bg-muted", "bg-primary/30", "bg-primary/55", "bg-primary/80", "bg-primary"]

const describe = (day: Date, listenedMs: number | undefined) =>
  `${listenedMs ? formatListened(listenedMs) : "Nothing"} on ${formatDay(day)}`

const Month: FC<{ days: Date[]; listenedMs: Map<string, number>; onHover: (day: string | undefined) => void }> = ({
  days,
  listenedMs,
  onHover,
}) => {
  const [first] = days
  const january = first.getMonth() === 0
  const weeks = Math.ceil((weekday(first) + days.length) / 7)
  return (
    <ListBoxSection
      className={cn(
        "grid min-w-7 grid-flow-col grid-rows-[--spacing(5)_repeat(7,var(--cell))] gap-1",
        january && "relative pl-7"
      )}
      style={{ gridTemplateColumns: `repeat(${weeks}, var(--cell))` }}
    >
      <Header className="text-muted-foreground col-span-full text-xs whitespace-nowrap">
        {first.toLocaleDateString(undefined, { month: "short" })}
        {january ? (
          <span className="text-foreground absolute top-6 bottom-0 left-0 w-4 rotate-180 text-center text-sm leading-4 font-medium [writing-mode:vertical-rl]">
            {first.getFullYear()}
          </span>
        ) : null}
      </Header>
      {days.map((day, index) => {
        const key = dayKey(day)
        const label = describe(day, listenedMs.get(key))
        return (
          <ListBoxItem
            key={key}
            id={key}
            textValue={label}
            aria-label={label}
            style={index === 0 ? { gridRowStart: weekday(day) + 2 } : {}}
            onHoverChange={hovering => onHover(hovering ? key : undefined)}
            className={cn(
              "data-focus-visible:ring-ring data-selected:ring-foreground cursor-pointer rounded-[3px] outline-none data-focus-visible:ring-2 data-selected:ring-2",
              LEVELS[listeningLevel(listenedMs.get(key) ?? 0)]
            )}
          />
        )
      })}
    </ListBoxSection>
  )
}

const Months: FC<{
  firstYear: number
  listenedMs: Map<string, number>
  selected: string | undefined
  onSelect: (day: string | undefined) => void
  onHover: (day: string | undefined) => void
}> = memo(({ firstYear, listenedMs, selected, onSelect, onHover }) => (
  <ListBox
    aria-label="Listening time per day"
    layout="grid"
    orientation="horizontal"
    selectionMode="single"
    selectedKeys={selected ? [selected] : []}
    onSelectionChange={keys => onSelect(keys === "all" ? undefined : [...keys].map(String)[0])}
    className="flex w-max gap-3"
  >
    {monthsSince(firstYear, new Date()).map(days => (
      <Month key={dayKey(days[0])} days={days} listenedMs={listenedMs} onHover={onHover} />
    ))}
  </ListBox>
))

export const ListeningGrid: FC<{
  listened: ListeningDay[]
  selected: string | undefined
  onSelect: (day: string | undefined) => void
}> = ({ listened, selected, onSelect }) => {
  const [hovered, setHovered] = useState<string>()

  const listenedMs = useMemo(() => new Map(listened.map(day => [day.date, day.listenedMs])), [listened])
  const firstYear = Math.min(new Date().getFullYear(), ...listened.map(({ date }) => Number(date.slice(0, 4))))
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
