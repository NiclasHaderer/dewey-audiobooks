import { cn } from "cn"
import {
  CalendarClockIcon,
  ChevronDownIcon,
  ChevronRightIcon,
  CircleAlertIcon,
  CircleCheckIcon,
  CircleDashedIcon,
  LoaderCircleIcon,
  PlayIcon,
  TriangleAlertIcon,
} from "lucide-react"
import { FC, ReactNode, useState } from "react"
import { JobKind, JobSummary, ScanReason, TaskError, TaskSubject, UUID } from "@dewey/client"
import { Progress } from "@dewey/components/generic/progress"
import { Link } from "@dewey/components/link.tsx"
import { JobToStart, RunJobDialog } from "@dewey/components/settings/run-job"
import { ScanScheduleDialog } from "@dewey/components/settings/scan-schedule"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { Badge } from "@dewey/components/ui/badge"
import { Button } from "@dewey/components/ui/button"
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from "@dewey/components/ui/collapsible"
import { Empty, EmptyDescription, EmptyHeader } from "@dewey/components/ui/empty"
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemFooter,
  ItemGroup,
  ItemMedia,
  ItemTitle,
} from "@dewey/components/ui/item"
import { Tooltip, TooltipTrigger } from "@dewey/components/ui/tooltip"
import { useJobs } from "@dewey/hooks/use-jobs"
import { useNow } from "@dewey/hooks/use-now"
import { ENTITIES, entityHref } from "@dewey/lib/entity-href"
import { useLibrary } from "@dewey/queries/library-queries"
import { useJobSchedule } from "@dewey/queries/system-queries"
import { formatDateTime, formatDuration, pluralize, timeAgo } from "@dewey/utils/utils"

type Task = JobKind["type"]

const TASKS: Record<Task, { label: string; description: string; unit: string; start?: JobToStart }> = {
  scan: {
    label: "Scan",
    description: "Looks for changed files",
    unit: "files",
    start: { type: "scan", reanalyze: false },
  },
  "auto-match": {
    label: "Auto match",
    description: "Finds missing metadata",
    unit: "items",
    start: { type: "auto-match" },
  },
  "file-changes": {
    label: "File changes",
    description: "Runs on its own when files change",
    unit: "changes",
  },
}

const REASONS: Record<ScanReason, string> = {
  REQUESTED: "Started by hand",
  STARTUP: "At startup",
  SCHEDULE: "On schedule",
  LIBRARY_CHANGED: "Library settings changed",
  MISSED_FILE_CHANGES: "File changes were missed",
}

const DOT: Record<JobSummary["progress"]["status"], string> = {
  WAITING: "bg-muted-foreground/30",
  ACTIVE: "bg-primary animate-pulse",
  SUCCEEDED: "bg-emerald-500",
  COMPLETED_WITH_FAILURES: "bg-amber-500",
}

const isRunning = (job: JobSummary) => job.progress.status === "ACTIVE" || job.progress.status === "WAITING"

const duration = (job: JobSummary) => job.finishedAt && formatDuration(job.startedAt ?? job.createdAt, job.finishedAt)

const LibraryName: FC<{ libraryId: UUID }> = ({ libraryId }) => useLibrary(libraryId).data?.name ?? "Deleted library"

const libraryOf = (kind: JobKind): UUID | null => (kind.type === "file-changes" ? null : kind.libraryId)

const Subject: FC<{ subject: TaskSubject }> = ({ subject }) => {
  switch (subject.type) {
    case "file":
      return <span className="font-medium break-all">{subject.path}</span>
    case "item": {
      const { label, type } = ENTITIES[subject.entity]
      return (
        <Link href={entityHref(type, subject.libraryId, subject.id)} className="font-medium underline">
          {label}
        </Link>
      )
    }
  }
}

// Every part starts with a dot, and the negative margin pushes the one at the start of each line out of view
const Separated: FC<{ parts: ReactNode[] }> = ({ parts }) => (
  <span className="block min-w-0 overflow-hidden">
    <span className="-ml-3 flex flex-wrap items-center gap-x-2 gap-y-0.5">
      {parts.filter(Boolean).map((part, index) => (
        <span key={index} className="flex items-center gap-x-2">
          <span aria-hidden className="bg-muted-foreground/60 size-1 shrink-0 rounded-full" />
          {part}
        </span>
      ))}
    </span>
  </span>
)

const StatusIcon: FC<{ job: JobSummary }> = ({ job }) => {
  const className = "size-4 shrink-0"
  switch (job.progress.status) {
    case "WAITING":
      return <CircleDashedIcon aria-label="Waiting" className={cn(className, "text-muted-foreground")} />
    case "ACTIVE":
      return <LoaderCircleIcon aria-label="Running" className={cn(className, "text-primary animate-spin")} />
    case "SUCCEEDED":
      return <CircleCheckIcon aria-label="Done" className={cn(className, "text-muted-foreground")} />
    case "COMPLETED_WITH_FAILURES":
      return <CircleAlertIcon aria-label="Done with failures" className={cn(className, "text-amber-500")} />
  }
}

const Counts: FC<{ job: JobSummary }> = ({ job }) => {
  const { total, succeeded, failed } = job.progress
  return (
    <span className="flex shrink-0 items-center gap-2 tabular-nums">
      <span>
        <span className="text-foreground">
          {succeeded + failed}/{total}
        </span>{" "}
        {TASKS[job.kind.type].unit}
      </span>
      {failed > 0 && <span className="text-destructive">{failed} failed</span>}
    </span>
  )
}

const RunStrip: FC<{ runs: JobSummary[] }> = ({ runs }) => {
  const recent = runs.slice(0, 10)
  if (recent.length === 0) return null
  const withFailures = recent.filter(job => job.progress.failed > 0).length
  return (
    <TooltipTrigger>
      <span className="flex shrink-0 flex-row-reverse items-center gap-1 rounded-sm">
        {recent.map((job, index) => (
          <span
            key={job.progress.jobId}
            className={cn("h-4 w-1.5 rounded-full", DOT[job.progress.status], index >= 5 && "max-sm:hidden")}
          />
        ))}
      </span>
      <Tooltip>
        Last {pluralize(recent.length, "run")}, {withFailures} with failures
      </Tooltip>
    </TooltipTrigger>
  )
}

const LiveRun: FC<{ job: JobSummary }> = ({ job }) => {
  const { status, total, succeeded, failed } = job.progress
  const libraryId = libraryOf(job.kind)
  return (
    <div className="flex flex-col gap-1.5">
      <div className="text-muted-foreground flex items-center justify-between gap-3 text-sm">
        <Separated
          parts={[
            libraryId && (
              <span className="text-foreground">
                <LibraryName libraryId={libraryId} />
              </span>
            ),
            status === "WAITING" ? "Waiting" : "Running",
          ]}
        />
        {status === "ACTIVE" && <Counts job={job} />}
      </div>
      <Progress
        aria-label={`${TASKS[job.kind.type].label} progress`}
        isIndeterminate={status === "WAITING" || total === 0}
        value={succeeded + failed}
        maxValue={total || 1}
      />
    </div>
  )
}

const LastRun: FC<{ job: JobSummary | undefined }> = ({ job }) => (
  <Badge
    variant="outline"
    className="text-muted-foreground h-7 rounded-[min(var(--radius-md),12px)] px-2.5 text-[0.8rem] font-normal [&>svg]:size-3.5!"
  >
    {job?.finishedAt ? (
      <>
        <StatusIcon job={job} />
        Ran {timeAgo(job.finishedAt)}
        {job.progress.failed > 0 && (
          <span className="text-amber-600 dark:text-amber-500">{job.progress.failed} failed</span>
        )}
      </>
    ) : (
      "Never ran"
    )}
  </Badge>
)

const ScanScheduleButton: FC = () => {
  const { data: schedule } = useJobSchedule()
  const [open, setOpen] = useState(false)
  if (!schedule) return null
  return (
    <>
      <Button variant="secondary" size="sm" className="font-normal" onPress={() => setOpen(true)}>
        <CalendarClockIcon />
        {schedule.nextScanAt ? `Next ${formatDateTime(schedule.nextScanAt)}` : "Not on a schedule"}
      </Button>
      <ScanScheduleDialog schedule={schedule} isOpen={open} onOpenChange={setOpen} />
    </>
  )
}

const TaskRow: FC<{ task: Task; runs: JobSummary[] }> = ({ task, runs }) => {
  const { label, description, start } = TASKS[task]
  const [running, setRunning] = useState(false)
  const [expanded, setExpanded] = useState(false)
  const live = runs.filter(isRunning)

  return (
    <Collapsible isExpanded={expanded} onExpandedChange={setExpanded} isDisabled={runs.length === 0}>
      <Item role="listitem" className="items-start gap-3 rounded-none p-4">
        <CollapsibleTrigger className="flex min-w-0 flex-1 items-start gap-3 text-left outline-none">
          <ChevronRightIcon
            className={cn(
              "text-muted-foreground mt-0.5 size-4 shrink-0 transition-transform",
              expanded && "rotate-90",
              runs.length === 0 && "invisible"
            )}
          />
          <ItemContent className="gap-0.5">
            <ItemTitle className="text-base">{label}</ItemTitle>
            <ItemDescription>{description}</ItemDescription>
          </ItemContent>
        </CollapsibleTrigger>
        <ItemActions className="gap-3">
          <RunStrip runs={runs} />
          {start && (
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
              <RunJobDialog job={start} label={label} isOpen={running} onOpenChange={setRunning} />
            </>
          )}
        </ItemActions>
        {(live.length === 0 || task === "scan") && (
          <ItemFooter className="flex-wrap justify-start pl-7">
            {live.length === 0 && <LastRun job={runs.find(job => job.finishedAt)} />}
            {task === "scan" && <ScanScheduleButton />}
          </ItemFooter>
        )}
        {live.length > 0 && (
          <ItemFooter className="flex-col items-stretch gap-3 pl-7">
            {live.map(job => (
              <LiveRun key={job.progress.jobId} job={job} />
            ))}
          </ItemFooter>
        )}
      </Item>
      <CollapsibleContent>
        <ItemGroup className="bg-muted/30 mx-4 mb-4 w-auto gap-0 divide-y overflow-hidden rounded-lg border sm:ml-11">
          {runs.map(job => (
            <RunRow key={job.progress.jobId} job={job} />
          ))}
        </ItemGroup>
      </CollapsibleContent>
    </Collapsible>
  )
}

const FAILURES_SHOWN = 20

const Failures: FC<{ errors: TaskError[] }> = ({ errors }) => {
  const [all, setAll] = useState(false)
  const shown = all ? errors : errors.slice(0, FAILURES_SHOWN)
  return (
    <div className="border-destructive/30 bg-destructive/5 flex flex-col gap-3 rounded-lg border p-3 text-sm">
      <ul className="flex flex-col gap-3">
        {shown.map((error, index) => (
          <li key={index} className="flex min-w-0 gap-2">
            <TriangleAlertIcon className="text-destructive mt-0.5 size-4 shrink-0" />
            <span className="flex min-w-0 flex-col">
              {error.subject && <Subject subject={error.subject} />}
              <span className="text-muted-foreground break-words">{error.message}</span>
            </span>
          </li>
        ))}
      </ul>
      {shown.length < errors.length && (
        <Button variant="ghost" size="sm" className="self-start" onPress={() => setAll(true)}>
          Show all {errors.length}
        </Button>
      )}
    </div>
  )
}

const RunRow: FC<{ job: JobSummary }> = ({ job }) => {
  const libraryId = libraryOf(job.kind)
  const { kind, progress } = job
  const [open, setOpen] = useState(false)
  return (
    <Item role="listitem" size="sm" className="items-start rounded-none px-3 py-2.5">
      <ItemMedia className="mt-0.5">
        <StatusIcon job={job} />
      </ItemMedia>
      <ItemContent className="gap-0.5">
        <ItemTitle className="line-clamp-none">
          <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
            {libraryId ? <LibraryName libraryId={libraryId} /> : timeAgo(job.startedAt ?? job.createdAt)}
            {kind.type === "scan" && <Badge variant="secondary">{REASONS[kind.reason]}</Badge>}
            {kind.type === "scan" && kind.reanalyze && <Badge variant="outline">Reanalysis</Badge>}
          </span>
        </ItemTitle>
        <ItemDescription>
          <Separated
            parts={[
              libraryId && timeAgo(job.startedAt ?? job.createdAt),
              duration(job),
              progress.status !== "WAITING" &&
                `${progress.succeeded + progress.failed}/${progress.total} ${TASKS[kind.type].unit}`,
            ]}
          />
        </ItemDescription>
      </ItemContent>
      {progress.failed > 0 && (
        <ItemActions>
          <Button
            variant="ghost"
            size="sm"
            className="text-destructive"
            aria-expanded={open}
            onPress={() => setOpen(!open)}
          >
            {progress.failed} failed
            <ChevronDownIcon className={cn("transition-transform", open && "rotate-180")} />
          </Button>
        </ItemActions>
      )}
      {open && (
        <ItemFooter className="block pl-7">
          <Failures errors={job.errors} />
        </ItemFooter>
      )}
    </Item>
  )
}

export const SettingsJobsOutlet = () => {
  const { connected, jobs } = useJobs()
  const runs = [...jobs].sort((a, b) => b.progress.jobId - a.progress.jobId)
  // The relative times are worked out while rendering, so without a tick they stand still while no job changes
  useNow(60_000)

  return (
    <SettingsSection title="Jobs">
      {!connected && jobs.length === 0 ? (
        <Empty>
          <EmptyHeader>
            <EmptyDescription>Connecting...</EmptyDescription>
          </EmptyHeader>
        </Empty>
      ) : (
        <>
          {!connected && (
            <p role="status" className="text-muted-foreground mb-3 flex items-center gap-2 text-sm">
              <LoaderCircleIcon className="size-4 animate-spin" />
              Reconnecting, the jobs below may be out of date
            </p>
          )}
          <ItemGroup className="shrink-0 gap-0 divide-y overflow-hidden rounded-xl border">
            {Object.keys(TASKS).map(task => (
              <TaskRow key={task} task={task} runs={runs.filter(job => job.kind.type === task)} />
            ))}
          </ItemGroup>
        </>
      )}
    </SettingsSection>
  )
}
