import { FC, ReactNode, useEffect, useMemo, useState } from "react"
import { ListeningDay } from "@dewey/client"
import { BookCovers } from "@dewey/components/history/book-covers"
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

const Sessions: FC<{ span: DaySpan; listened: ListeningDay[] }> = ({ span, listened }) => {
  const history = useListeningHistory(span)
  const pages = history.data?.pages
  // A new session pushes all others down by one. If one is saved between loading two pages, the last session of the
  // first page is also the first of the second, so duplicates are dropped.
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
  if (!entries.length) return <Nothing filtered={!!span.from} />
  return (
    <>
      <SessionList entries={entries} listened={listened} onEndReached={() => setReachedEndOf(entries)} />
      {isFetchNextPageError ? <QueryError error={history.error} onRetry={() => void fetchNextPage()} /> : null}
    </>
  )
}

const Books: FC<{ span: DaySpan }> = ({ span }) => (
  <QueryView query={useListenedBooks(span)}>
    {books => (books.length ? <BookRanking books={books} /> : <Nothing filtered={!!span.from} />)}
  </QueryView>
)

const Covers: FC<{ span: DaySpan }> = ({ span }) => (
  <QueryView query={useListenedBooks(span)}>
    {books => (books.length ? <BookCovers books={books} /> : <Nothing filtered={!!span.from} />)}
  </QueryView>
)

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

  const daySpan: DaySpan | undefined = day ? { from: day, to: day } : undefined
  const sessionsSpan = daySpan ?? {}
  const booksSpan = daySpan ?? spans.find(({ label }) => label === spanLabel)?.value ?? {}

  const sessionsHead = (
    <SectionHead title="History">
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
            <Covers span={booksSpan} />
          </section>
          <section className="mt-8">
            {sessionsHead}
            <Sessions span={sessionsSpan} listened={listened} />
          </section>
        </>
      ) : (
        <SwipeColumns className="mt-8">
          <Column name="sessions">
            {sessionsHead}
            <Sessions span={sessionsSpan} listened={listened} />
          </Column>
          <Column name="books">
            {booksHead}
            <Books span={booksSpan} />
          </Column>
        </SwipeColumns>
      )}
    </>
  )
}

export const SettingsHistoryOutlet = () => (
  <SettingsSection title="Listening">
    <QueryView query={useListeningDays()}>{listened => <History listened={listened} />}</QueryView>
  </SettingsSection>
)
