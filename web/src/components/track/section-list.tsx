import { FC, ReactNode, memo, useCallback, useDeferredValue, useEffect, useRef } from "react"
import { detailLabel } from "@dewey/components/detail/detail-layout"
import { Skeleton } from "@dewey/components/ui/skeleton"
import { Section } from "@dewey/playback"
import { SectionRow } from "./section-row"

// More than fit on a phone screen.
const FIRST_ROWS = 15

const TITLE_WIDTHS = ["w-3/5", "w-4/5", "w-2/3", "w-1/2", "w-3/4"]

export const SectionListSkeleton: FC<{ count?: number }> = ({ count = 5 }) => (
  <ul className="flex flex-col">
    {Array.from({ length: count }, (_, index) => (
      <li key={index} className="border-border/60 flex items-center gap-4 border-b px-2 py-3.5">
        <span className="flex w-7 shrink-0 justify-center">
          <Skeleton className="h-3 w-3" />
        </span>
        <span className="min-w-0 grow text-sm sm:text-base">
          <Skeleton className={`h-[1.25em] ${TITLE_WIDTHS[index % TITLE_WIDTHS.length]}`} />
        </span>
        <Skeleton className="h-3 w-10 shrink-0" />
        <Skeleton className="size-7 shrink-0 rounded-full" />
      </li>
    ))}
  </ul>
)

export const SectionList: FC<{
  sections: Section[]
  label?: ReactNode
  trailing?: ReactNode
  activeIndex?: number
  playedCount?: number
  playing: boolean
  disabled?: boolean
  scrollTitles?: boolean
  className?: string
  onStart: (index: number) => void
  onToggle: (shouldPlay: boolean) => void
}> = memo(
  ({
    sections,
    label,
    trailing,
    activeIndex,
    playedCount = 0,
    playing,
    disabled,
    scrollTitles,
    className,
    onStart,
    onToggle,
  }) => {
    // The rows skip rendering unless they change, so they need handlers that stay the same.
    const handlers = useRef({ onStart, onToggle })
    useEffect(() => {
      handlers.current = { onStart, onToggle }
    })
    const start = useCallback((index: number) => handlers.current.onStart(index), [])
    const toggle = useCallback((shouldPlay: boolean) => handlers.current.onToggle(shouldPlay), [])

    // A book can have hundreds of chapters. Mounting them all at once would hold up the page they are on, so the rows
    // below the screen follow in a render React can interrupt.
    const count = useDeferredValue(sections.length, FIRST_ROWS)

    return (
      <section className={className}>
        {label ? (
          <h2 className={`${detailLabel} border-border/60 flex items-center justify-between border-y py-2.5`}>
            <span>{label}</span>
            {trailing ? <span>{trailing}</span> : null}
          </h2>
        ) : null}
        <ul className="flex flex-col">
          {sections.slice(0, count).map((section, index) => (
            <SectionRow
              key={index}
              {...section}
              index={index}
              played={index < playedCount}
              disabled={disabled}
              scrollTitle={scrollTitles}
              state={index === activeIndex ? (playing ? "playing" : "paused") : "idle"}
              startPlayback={start}
              togglePlayback={toggle}
            />
          ))}
        </ul>
      </section>
    )
  }
)
