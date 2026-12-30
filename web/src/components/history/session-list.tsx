import { PlayIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { ListeningHistoryEntry } from "@dewey/client"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { Link } from "@dewey/components/link.tsx"
import { toReadableTime, toRuntime } from "@dewey/components/track/track-time-format"
import { Button } from "@dewey/components/ui/button"
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemMedia,
  ItemTitle,
} from "@dewey/components/ui/item"
import { entityHref } from "@dewey/lib/entity-href"
import { dayKey, formatDay } from "@dewey/lib/listening-days"
import { playback } from "@dewey/playback"

const formatTime = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })

const SessionRow: FC<{ entry: ListeningHistoryEntry }> = ({ entry: { book, session } }) => {
  const from = toReadableTime(session.startPositionMs / 1000)
  return (
    <div role="listitem" className="-mx-3">
      <Item className="no-touch:hover:bg-muted has-[a:active]:bg-muted has-[a:focus-visible]:ring-ring/50 relative has-[a:focus-visible]:ring-3">
        <ItemMedia variant="image" className="relative size-14 rounded-lg">
          <CoverImage image={book?.cover} className="size-full" iconClassName="size-5" alt="" />
        </ItemMedia>
        <ItemContent className="min-w-0">
          <ItemTitle className="w-auto">
            {book ? (
              <Link
                href={entityHref("books", book.libraryId, book.id, book.title)}
                className="truncate outline-none after:absolute after:inset-0"
              >
                {book.title}
              </Link>
            ) : (
              <span className="text-muted-foreground">Unknown book</span>
            )}
          </ItemTitle>
          <ItemDescription className="line-clamp-1 text-xs tabular-nums">
            {toRuntime(session.listenedMs / 1000)}, {formatTime(session.startedAt)} - {formatTime(session.endedAt)}
          </ItemDescription>
        </ItemContent>
        {book ? (
          <ItemActions>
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
          </ItemActions>
        ) : null}
      </Item>
    </div>
  )
}

export const SessionList: FC<{ entries: ListeningHistoryEntry[]; action: ReactNode }> = ({ entries, action }) => {
  const byDay = Map.groupBy(entries, entry => dayKey(new Date(entry.session.startedAt)))
  return [...byDay].map(([day, sessions], index) => (
    <section key={day}>
      <div className="mb-1 flex items-center justify-between gap-2">
        <h3 className="text-sm font-medium">{formatDay(new Date(sessions[0].session.startedAt))}</h3>
        {index === 0 ? action : null}
      </div>
      <ItemGroup className="gap-1">
        {sessions.map(entry => (
          <SessionRow key={entry.session.id} entry={entry} />
        ))}
      </ItemGroup>
    </section>
  ))
}
