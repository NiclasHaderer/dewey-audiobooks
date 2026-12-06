import { cn } from "cn"
import { ChevronRightIcon, PlayIcon, TriangleAlertIcon } from "lucide-react"
import { FC, ReactNode, useState } from "react"
import { JobSubject, JobSummary, JobType, MatchableEntity, UUID } from "@dewey/client"
import { Link } from "@dewey/components/link.tsx"
import { RunJobDialog } from "@dewey/components/settings/run-job"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { Badge } from "@dewey/components/ui/badge"
import { Button } from "@dewey/components/ui/button"
import { Empty, EmptyDescription, EmptyHeader } from "@dewey/components/ui/empty"
import { useJobs } from "@dewey/hooks/use-jobs"
import { useLibrary } from "@dewey/queries/library-queries"

const TYPES: Record<JobType, { label: string; description: string; unit: string; runnable: boolean }> = {
  SCAN: {
    label: "Scan",
    description: "Reads the library folders for new, changed and removed files",
    unit: "files",
    runnable: true,
  },
  REANALYZE: {
    label: "Reanalysis",
    description: "Reads every file in the library folders again, whether it changed or not",
    unit: "files",
    runnable: true,
  },
  AUTO_MATCH: {
    label: "Auto match",
    description: "Looks up metadata for books, authors and series that have no match yet",
    unit: "items",
    runnable: true,
  },
  FILE_CHANGES: {
    label: "File changes",
    description: "Runs on its own whenever files in a library change",
    unit: "changes",
    runnable: false,
  },
}

const STATUS: Record<
  JobSummary["progress"]["status"],
  { label: string; variant: "default" | "secondary" | "destructive" }
> = {
  WAITING: { label: "Waiting", variant: "secondary" },
  ACTIVE: { label: "Running", variant: "default" },
  SUCCEEDED: { label: "Done", variant: "secondary" },
  COMPLETED_WITH_FAILURES: { label: "Failed", variant: "destructive" },
}

const ENTITIES: Record<MatchableEntity, { label: string; path: string }> = {
  BOOK: { label: "Book", path: "books" },
  AUTHOR: { label: "Author", path: "authors" },
  SERIES: { label: "Series", path: "series" },
}

const LibraryName: FC<{ libraryId: UUID }> = ({ libraryId }) => useLibrary(libraryId)?.name ?? "Deleted library"

// Right to left only so the line starts scrolled to its end, where a path names the file
const FilePath: FC<{ path: string }> = ({ path }) => (
  <span dir="rtl" className="[scrollbar-width:none] overflow-x-auto whitespace-nowrap">
    <bdi>
      <span className="text-muted-foreground">{path.slice(0, path.lastIndexOf("/") + 1)}</span>
      <span className="font-medium">{path.slice(path.lastIndexOf("/") + 1)}</span>
    </bdi>
  </span>
)

const Subject: FC<{ subject: JobSubject }> = ({ subject }) => {
  switch (subject.type) {
    case "library":
      return <LibraryName libraryId={subject.libraryId} />
    case "file":
      return <FilePath path={subject.path} />
    case "item": {
      const { label, path } = ENTITIES[subject.entity]
      return (
        <Link href={`/libraries/${subject.libraryId}/${path}/${subject.id}`} className="font-medium underline">
          {label}
        </Link>
      )
    }
  }
}

const time = (iso: string) => new Date(iso).toLocaleTimeString()

const seconds = (from: string, to: string) => {
  const ms = new Date(to).getTime() - new Date(from).getTime()
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

const when = (job: JobSummary): string[] => {
  if (job.finishedAt) {
    return [`Finished ${time(job.finishedAt)}`, `took ${seconds(job.startedAt ?? job.createdAt, job.finishedAt)}`]
  }
  if (job.startedAt) return [`Started ${time(job.startedAt)}`]
  return [`Queued ${time(job.createdAt)}`]
}

type Run = { job: JobSummary; parts: JobSummary[] }

// A job that hands its work to others, like a scan to its file imports, is counted by what they did
const counts = ({ job, parts }: Run) => {
  const progress = parts.length > 0 ? parts.map(part => part.progress) : [job.progress]
  const sum = (key: "total" | "succeeded" | "failed") => progress.reduce((all, p) => all + p[key], 0)
  return { total: sum("total"), done: sum("succeeded") + sum("failed"), failed: sum("failed") }
}

const toRuns = (jobs: JobSummary[]): Run[] => {
  const ids = new Set(jobs.map(job => job.progress.jobId))
  const isPart = (job: JobSummary) => job.parentId !== null && ids.has(job.parentId)
  return jobs
    .filter(job => !isPart(job))
    .map(job => ({ job, parts: jobs.filter(part => part.parentId === job.progress.jobId) }))
    .sort((a, b) => b.job.progress.jobId - a.job.progress.jobId)
}

// Counted like the progress, so a scan whose own walk went fine still fails with its file imports
const Status: FC<{ run: Run }> = ({ run }) => {
  const status = run.job.progress.status
  const failed = status === "SUCCEEDED" && counts(run).failed > 0
  const { label, variant } = STATUS[failed ? "COMPLETED_WITH_FAILURES" : status]
  return <Badge variant={variant}>{label}</Badge>
}

const Separated: FC<{ parts: ReactNode[] }> = ({ parts }) => (
  <span className="flex min-w-0 flex-wrap items-center gap-x-2 max-sm:flex-col max-sm:items-start">
    {parts.map((part, index) => (
      <span key={index} className="flex items-center gap-x-2">
        {index > 0 && <span aria-hidden className="bg-muted-foreground/60 size-1 rounded-full max-sm:hidden" />}
        {part}
      </span>
    ))}
  </span>
)

// Name and status on top, then what and when on the left and how far on the right, which moves below on a narrow
// screen
const RunLines: FC<{ name: ReactNode; status: ReactNode; facts: ReactNode[]; progress?: ReactNode }> = ({
  name,
  status,
  facts,
  progress,
}) => (
  <span className="flex min-w-0 grow flex-col gap-1">
    <span className="flex items-center justify-between gap-3">
      {name}
      {status}
    </span>
    <span className="text-muted-foreground flex flex-wrap items-center justify-between gap-x-3 gap-y-1 text-sm">
      <Separated parts={facts} />
      {progress}
    </span>
  </span>
)

const Progress: FC<{ run: Run; unit: string }> = ({ run, unit }) => {
  // A waiting scan has not opened its file imports yet, so its own single task would read as one file
  if (run.job.progress.status === "WAITING") return null
  const { total, done, failed } = counts(run)
  return (
    <span className="flex shrink-0 items-center gap-3 whitespace-nowrap tabular-nums">
      <span>
        <span className="text-foreground">
          {done}/{total}
        </span>{" "}
        {unit}
      </span>
      {failed > 0 && <span className="text-destructive">{failed} failed</span>}
    </span>
  )
}

// The server keeps only the first few failures of each job, so the rest are counted instead of listed
const Failures: FC<{ run: Run }> = ({ run }) => {
  const errors = [run.job, ...run.parts].flatMap(job => job.errors)
  if (errors.length === 0) return null
  const unlisted = counts(run).failed - errors.length
  return (
    <ul className="border-destructive/30 bg-destructive/5 mt-1 flex flex-col gap-2 rounded-lg border p-3 text-sm">
      {errors.map((error, index) => (
        <li key={index} className="flex min-w-0 gap-2">
          <TriangleAlertIcon className="text-destructive mt-0.5 size-4 shrink-0" />
          <span className="flex min-w-0 flex-col">
            {error.subject && <Subject subject={error.subject} />}
            <span className="text-muted-foreground line-clamp-2 break-words">{error.message}</span>
          </span>
        </li>
      ))}
      {unlisted > 0 && <li className="text-muted-foreground pl-6">and {unlisted} more failed</li>}
    </ul>
  )
}

const JobTypeCard: FC<{ type: JobType; runs: Run[] }> = ({ type, runs }) => {
  const { label, description, unit, runnable } = TYPES[type]
  const [expanded, setExpanded] = useState(false)
  const [running, setRunning] = useState(false)
  const latest = runs[0]

  return (
    <div className="bg-muted/50 rounded-xl">
      <div className="flex items-center gap-3 p-3">
        <button
          type="button"
          aria-expanded={expanded}
          disabled={runs.length === 0}
          onClick={() => setExpanded(!expanded)}
          className="flex min-w-0 grow items-start gap-3 text-left"
        >
          <ChevronRightIcon
            className={cn(
              "text-muted-foreground mt-1 size-4 shrink-0 transition-transform",
              expanded && "rotate-90",
              runs.length === 0 && "invisible"
            )}
          />
          <RunLines
            name={<span className="font-medium">{label}</span>}
            status={latest ? <Status run={latest} /> : <span className="text-muted-foreground text-sm">Never ran</span>}
            facts={
              latest
                ? [
                    latest.job.subject && (
                      <span className="text-foreground">
                        <Subject subject={latest.job.subject} />
                      </span>
                    ),
                    ...when(latest.job),
                  ].filter(Boolean)
                : [description]
            }
            progress={latest && <Progress run={latest} unit={unit} />}
          />
        </button>
        {runnable && (
          <>
            <Button
              variant="outline"
              size="sm"
              aria-label={`Run ${label.toLowerCase()}`}
              onPress={() => setRunning(true)}
            >
              <PlayIcon />
              <span className="max-sm:hidden">Run</span>
            </Button>
            <RunJobDialog type={type} label={label} isOpen={running} onOpenChange={setRunning} />
          </>
        )}
      </div>
      {expanded && (
        <ul className="flex flex-col gap-1 px-3 pb-3 pl-10">
          {runs.map(run => (
            <li key={run.job.progress.jobId} className="flex flex-col gap-1 rounded-md px-3 py-2">
              <RunLines
                name={run.job.subject ? <Subject subject={run.job.subject} /> : label}
                status={<Status run={run} />}
                facts={when(run.job)}
                progress={<Progress run={run} unit={unit} />}
              />
              <Failures run={run} />
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

export const SettingsJobsOutlet = () => {
  const { connected, jobs } = useJobs()
  const runs = toRuns(jobs)

  return (
    <SettingsSection title="Jobs">
      {!connected && jobs.length === 0 ? (
        <Empty>
          <EmptyHeader>
            <EmptyDescription>Connecting...</EmptyDescription>
          </EmptyHeader>
        </Empty>
      ) : (
        <div className="flex flex-col gap-2">
          {Object.keys(TYPES).map(type => (
            <JobTypeCard key={type} type={type} runs={runs.filter(run => run.job.type === type)} />
          ))}
        </div>
      )}
    </SettingsSection>
  )
}
