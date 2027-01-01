import { cn } from "cn"
import { PlayIcon } from "lucide-react"
import { FC, memo, useMemo, useState } from "react"
import { Virtuoso } from "react-virtuoso"
import { ListeningDay, ListeningHistoryEntry } from "@dewey/client"
import { HistoryRow } from "@dewey/components/history/history-row"
import { toReadableTime, toRuntime } from "@dewey/components/track/track-time-format"
import { Button } from "@dewey/components/ui/button"
import { dayKey, formatDay, formatListened } from "@dewey/lib/listening-days"
import { playback } from "@dewey/playback"

const formatTime = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })

// The list draws every mounted row again each time one scrolls in or out.
const SessionRow: FC<{ entry: ListeningHistoryEntry }> = memo(({ entry: { book, session } }) => {
  const from = toReadableTime(session.startPositionMs / 1000)
  return (
    <HistoryRow
      book={book}
      description={`${toRuntime(session.listenedMs / 1000)}, ${formatTime(session.startedAt)} - ${formatTime(session.endedAt)}`}
    >
      {book ? (
        <Button
          variant="ghost"
          className="relative tabular-nums"
          aria-label={`Play ${book.title} from ${from}`}
          onPress={() =>
            void playback.play({ libraryId: book.libraryId, bookId: book.id }, { at: session.startPositionMs })
          }
        >
          <PlayIcon /> {from}
        </Button>
      ) : null}
    </HistoryRow>
  )
})

// Otherwise every row counts as high as the first one, a heading, until it is drawn.
const SESSION_HEIGHT = 82

type Row = { heading: string; listenedMs: number | undefined } | { entry: ListeningHistoryEntry }

// The entries of the last day can still be incomplete, so its time cannot be added up from them.
const toRows = (entries: ListeningHistoryEntry[], listened: ListeningDay[]): Row[] => {
  const listenedMs = new Map(listened.map(day => [day.date, day.listenedMs]))
  const byDay = Map.groupBy(entries, entry => dayKey(new Date(entry.session.startedAt)))
  return [...byDay].flatMap(([day, sessions]) => [
    { heading: formatDay(new Date(sessions[0].session.startedAt)), listenedMs: listenedMs.get(day) },
    ...sessions.map(entry => ({ entry })),
  ])
}

export const SessionList: FC<{
  entries: ListeningHistoryEntry[]
  listened: ListeningDay[]
  onEndReached: () => void
}> = ({ entries, listened, onEndReached }) => {
  const [element, setElement] = useState<HTMLElement | null>(null)
  const scroller = element?.closest<HTMLElement>("[data-scroller], main")
  const rows = useMemo(() => toRows(entries, listened), [entries, listened])

  return (
    <div ref={setElement} role="list">
      {scroller ? (
        <Virtuoso
          customScrollParent={scroller}
          data={rows}
          computeItemKey={(_, row) => ("entry" in row ? row.entry.session.id : row.heading)}
          defaultItemHeight={SESSION_HEIGHT}
          increaseViewportBy={1000}
          endReached={onEndReached}
          // The distances are paddings, because the list cannot measure margins.
          itemContent={(index, row) =>
            "entry" in row ? (
              <div className="pb-1">
                <SessionRow entry={row.entry} />
              </div>
            ) : (
              <h3 className={cn("flex justify-between gap-2 pb-1 text-sm font-medium", index > 0 && "pt-8")}>
                {row.heading}
                {row.listenedMs ? (
                  <span className="text-muted-foreground font-normal tabular-nums">
                    {formatListened(row.listenedMs)}
                  </span>
                ) : null}
              </h3>
            )
          }
        />
      ) : null}
    </div>
  )
}
