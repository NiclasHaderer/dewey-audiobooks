import { cn } from "cn"
import { FC, useState } from "react"
import { ListBox, ListBoxItem } from "react-aria-components"
import { ListeningDay } from "@dewey/client"
import { toRuntime } from "@dewey/components/track/track-time-format"
import { dayKey, daysOfLastYear, formatDay, listeningLevel, WEEKS } from "@dewey/lib/listening-days"

const LEVELS = ["bg-muted", "bg-primary/30", "bg-primary/55", "bg-primary/80", "bg-primary"]

const COLUMNS = "grid w-max grid-flow-col grid-cols-[repeat(53,var(--cell))] gap-1"

const MonthLabels: FC<{ days: Date[] }> = ({ days }) => (
  <div aria-hidden className={cn(COLUMNS, "text-muted-foreground mb-1 h-4 text-xs")}>
    {Array.from({ length: WEEKS - 2 }, (_, week) => ({ week, monday: days[week * 7] }))
      .filter(({ monday }) => monday.getDate() <= 7)
      .map(({ week, monday }) => (
        <span key={week} className="row-start-1 whitespace-nowrap" style={{ gridColumnStart: week + 1 }}>
          {monday.toLocaleDateString(undefined, { month: "short" })}
        </span>
      ))}
  </div>
)

export const ListeningGrid: FC<{
  listened: ListeningDay[]
  selected: string | undefined
  onSelect: (day: string | undefined) => void
}> = ({ listened, selected, onSelect }) => {
  const days = daysOfLastYear(new Date())
  const [hovered, setHovered] = useState<string>()

  const listenedMs = new Map(listened.map(day => [day.date, day.listenedMs]))
  const describe = (day: Date) => {
    const ms = listenedMs.get(dayKey(day))
    return `${ms ? toRuntime(ms / 1000) : "Nothing"} on ${formatDay(day)}`
  }

  const shown = days.find(day => dayKey(day) === (hovered ?? selected))
  const totalMs = listened.reduce((sum, day) => sum + day.listenedMs, 0)

  return (
    <div className="flex flex-col gap-2 [--cell:--spacing(4)] md:[--cell:--spacing(3)]">
      {/* Right to left only so that a narrow screen starts at the end of the year. */}
      <div dir="rtl" className="-mx-1 overflow-x-auto px-1 pb-2">
        <div dir="ltr" className="mr-auto w-max">
          <MonthLabels days={days} />
          <ListBox
            aria-label="Listening time per day"
            layout="grid"
            orientation="horizontal"
            selectionMode="single"
            selectedKeys={selected ? [selected] : []}
            onSelectionChange={keys => onSelect(keys === "all" ? undefined : [...keys].map(String)[0])}
            className={cn(COLUMNS, "grid-rows-[repeat(7,var(--cell))]")}
          >
            {days.map(day => {
              const key = dayKey(day)
              const label = describe(day)
              return (
                <ListBoxItem
                  key={key}
                  id={key}
                  textValue={label}
                  aria-label={label}
                  onHoverChange={hovering => setHovered(hovering ? key : undefined)}
                  className={cn(
                    "data-focus-visible:ring-ring data-selected:ring-foreground cursor-pointer rounded-[3px] outline-none data-focus-visible:ring-2 data-selected:ring-2",
                    LEVELS[listeningLevel(listenedMs.get(key) ?? 0)]
                  )}
                />
              )
            })}
          </ListBox>
        </div>
      </div>
      <div className="text-muted-foreground flex flex-wrap items-center justify-between gap-x-4 gap-y-1 text-xs">
        <span className="tabular-nums">
          {shown ? describe(shown) : `${totalMs ? toRuntime(totalMs / 1000) : "Nothing"} in the last year`}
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
