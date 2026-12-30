import { FC, ReactNode, useEffect, useMemo, useState } from "react"
import { ListeningDay } from "@dewey/client"
import { BookCovers, COVERS_PER_ROW } from "@dewey/components/history/book-covers"
import { BookRanking } from "@dewey/components/history/book-ranking"
import { ListeningGrid } from "@dewey/components/history/listening-grid"
import { SessionList } from "@dewey/components/history/session-list"
import { SwipeColumns } from "@dewey/components/history/swipe-columns"
import { OptionSelect } from "@dewey/components/input/option-select"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryError, QueryView } from "@dewey/components/status-page"
import { Button } from "@dewey/components/ui/button"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { DaySpan, firstYearOf, spanOfLastDays, spanOfYear } from "@dewey/lib/listening-days"
import { useListenedBooks, useListeningDays, useListeningHistory } from "@dewey/queries/history-queries"

const Nothing: FC<{ filtered: boolean }> = ({ filtered }) => (
  <p className="text-muted-foreground text-sm">
    {filtered ? "You did not listen to anything in this time." : "What you listen to shows up here."}
  </p>
)

const Sessions: FC<{ day: string | undefined }> = ({ day }) => {
  const history = useListeningHistory(day)
  const pages = history.data?.pages
  // A session saved in the meantime moves the last one of a page to the start of the next.
  const entries = useMemo(
    () => [...new Map(pages?.flatMap(page => page.items).map(entry => [entry.session.id, entry])).values()],
    [pages]
  )
  const { hasNextPage, isFetching, isFetchNextPageError, fetchNextPage } = history
  // The list reports its end only once per entries, and that can be while nothing can be loaded, such as during a
  // refetch or while offline.
  const [reachedEndOf, setReachedEndOf] = useState<typeof entries>()
  useEffect(() => {
    if (reachedEndOf === entries && hasNextPage && !isFetching && !isFetchNextPageError) void fetchNextPage()
  }, [reachedEndOf, entries, hasNextPage, isFetching, isFetchNextPageError, fetchNextPage])

  if (history.isLoadingError) return <QueryError error={history.error} onRetry={() => void history.refetch()} />
  if (!history.data) return null
  if (!entries.length) return <Nothing filtered={!!day} />
  return (
    <>
      <SessionList entries={entries} onEndReached={() => setReachedEndOf(entries)} />
      {isFetchNextPageError ? <QueryError error={history.error} onRetry={() => void fetchNextPage()} /> : null}
    </>
  )
}

const Books: FC<{ span: DaySpan }> = ({ span }) => (
  <QueryView query={useListenedBooks(span)}>
    {books => (books.length ? <BookRanking books={books} /> : <Nothing filtered={!!span.from} />)}
  </QueryView>
)

const Covers: FC<{ span: DaySpan }> = ({ span }) => {
  const [all, setAll] = useState(false)
  return (
    <QueryView query={useListenedBooks(span)}>
      {books => (
        <>
          {books.length ? (
            <BookCovers books={all ? books : books.slice(0, COVERS_PER_ROW)} />
          ) : (
            <Nothing filtered={!!span.from} />
          )}
          {books.length > COVERS_PER_ROW ? (
            <Button variant="ghost" className="mt-3 -ml-2.5" onPress={() => setAll(!all)}>
              {all ? "Show fewer" : `Show all ${books.length}`}
            </Button>
          ) : null}
        </>
      )}
    </QueryView>
  )
}

const spanOptions = (firstYear: number): { value: DaySpan; label: string }[] => {
  const today = new Date()
  const thisYear = today.getFullYear()
  const years = Array.from({ length: thisYear - firstYear + 1 }, (_, index) => thisYear - index)
  return [
    { value: spanOfLastDays(7, today), label: "Last 7 days" },
    { value: spanOfLastDays(30, today), label: "Last 30 days" },
    { value: spanOfLastDays(365, today), label: "Last 12 months" },
    ...years.map(year => ({ value: spanOfYear(year), label: String(year) })),
    { value: {}, label: "All time" },
  ]
}

const SectionHead: FC<{ title: string; children: ReactNode }> = ({ title, children }) => (
  <div className="mb-2 flex min-h-8 items-center justify-between gap-2">
    <h3 className="text-base font-medium">{title}</h3>
    {children}
  </div>
)

const Column: FC<{ name: string; children: [ReactNode, ReactNode] }> = ({ name, children: [head, list] }) => (
  <div className="flex h-full flex-col">
    {head}
    <div
      data-scroller={name}
      className="-mx-3 min-h-0 grow touch-pan-y overflow-hidden px-3 group-data-filling/columns:overflow-y-auto"
    >
      {list}
    </div>
  </div>
)

const History: FC<{ listened: ListeningDay[] }> = ({ listened }) => {
  const wide = useBreakpoint("md")
  const [day, setDay] = useState<string>()
  const [spanLabel, setSpanLabel] = useState("Last 30 days")
  const spans = spanOptions(firstYearOf(listened))
  const span = spans.find(({ label }) => label === spanLabel)?.value ?? {}

  const shownSpan = day ? { from: day, to: day } : span

  const sessionsHead = (
    <SectionHead title="Sessions">
      {day ? (
        <Button variant="ghost" onPress={() => setDay(undefined)}>
          Show all days
        </Button>
      ) : null}
    </SectionHead>
  )
  const booksHead = (
    <SectionHead title="Most listened">
      {day ? null : (
        <OptionSelect
          title="Time span"
          aria-label="Time span"
          hDir="right"
          options={spans.map(({ label }) => label)}
          value={spanLabel}
          onChange={setSpanLabel}
        />
      )}
    </SectionHead>
  )

  return (
    <>
      <ListeningGrid listened={listened} selected={day} onSelect={setDay} />
      {wide ? (
        <>
          <section className="mt-8">
            {booksHead}
            <Covers span={shownSpan} />
          </section>
          <section className="mt-8">
            {sessionsHead}
            <Sessions day={day} />
          </section>
        </>
      ) : (
        <SwipeColumns className="mt-8">
          <Column name="sessions">
            {sessionsHead}
            <Sessions day={day} />
          </Column>
          <Column name="books">
            {booksHead}
            <Books span={shownSpan} />
          </Column>
        </SwipeColumns>
      )}
    </>
  )
}

export const SettingsHistoryOutlet = () => (
  <SettingsSection title="Listening history">
    <QueryView query={useListeningDays()}>{listened => <History listened={listened} />}</QueryView>
  </SettingsSection>
)
