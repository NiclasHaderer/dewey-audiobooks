import { FC, useState } from "react"
import { ListeningGrid } from "@dewey/components/history/listening-grid"
import { SessionList } from "@dewey/components/history/session-list"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryError, QueryView } from "@dewey/components/status-page"
import { Button } from "@dewey/components/ui/button"
import { useListeningDays, useListeningHistory } from "@dewey/queries/history-queries"

const Sessions: FC<{ day: string | undefined; onShowAll: () => void }> = ({ day, onShowAll }) => {
  const history = useListeningHistory(day)
  if (history.isLoadingError) return <QueryError error={history.error} onRetry={() => void history.refetch()} />
  if (!history.data) return null
  // A session saved in the meantime moves the last one of a page to the start of the next.
  const byId = new Map(history.data.pages.flatMap(page => page.items).map(entry => [entry.session.id, entry]))
  const entries = [...byId.values()]

  const showAll = day ? (
    <Button variant="ghost" size="sm" className="-my-2 -mr-2 shrink-0" onPress={onShowAll}>
      Show all days
    </Button>
  ) : null

  return (
    <div className="mt-8 flex flex-col gap-6">
      {entries.length ? (
        <SessionList entries={entries} action={showAll} />
      ) : (
        <div className="flex items-center justify-between gap-2">
          <p className="text-muted-foreground text-sm">
            {day ? "You did not listen to anything on this day." : "What you listen to shows up here."}
          </p>
          {showAll}
        </div>
      )}
      {history.hasNextPage ? (
        <Button
          variant="outline"
          className="self-center"
          isDisabled={history.isFetchingNextPage}
          onPress={() => void history.fetchNextPage()}
        >
          Show more
        </Button>
      ) : null}
    </div>
  )
}

export const SettingsHistoryOutlet = () => {
  const [day, setDay] = useState<string>()
  return (
    <SettingsSection title="Listening history">
      <QueryView query={useListeningDays()}>
        {listened => (
          <>
            <ListeningGrid listened={listened} selected={day} onSelect={setDay} />
            <Sessions day={day} onShowAll={() => setDay(undefined)} />
          </>
        )}
      </QueryView>
    </SettingsSection>
  )
}
