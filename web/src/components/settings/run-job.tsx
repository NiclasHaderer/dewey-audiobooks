import { PlayIcon } from "lucide-react"
import { useState } from "react"
import { StartJobs, UUID } from "@dewey/client"
import { LabelledCheckbox } from "@dewey/components/input/checkbox-line"
import { OptionSelect } from "@dewey/components/input/option-select"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { useLibraries } from "@dewey/queries/library-queries"
import { useStartJobs } from "@dewey/queries/system-queries"

const ALL = "all"

type LibraryChoice = UUID | typeof ALL

type StartType = StartJobs["type"]

// A job to start, still without the libraries the dialog picks
export type JobToStart = { [T in StartType]: Omit<Extract<StartJobs, { type: T }>, "libraryIds"> }[StartType]

// Picking all libraries and picking single ones exclude each other, so whichever was picked last wins
const pick = (previous: LibraryChoice[], next: LibraryChoice[]): LibraryChoice[] => {
  const added = next.filter(choice => !previous.includes(choice))
  if (added.includes(ALL)) return [ALL]
  return next.length > 1 ? next.filter(choice => choice !== ALL) : next
}

export const RunJobDialog = ({
  job,
  label,
  isOpen,
  onOpenChange,
}: {
  job: JobToStart
  label: string
  isOpen: boolean
  onOpenChange: (open: boolean) => void
}) => (
  <TitledDialog
    isOpen={isOpen}
    onOpenChange={onOpenChange}
    title={`Run ${label.toLowerCase()}`}
    className="sm:max-w-md"
  >
    <RunJobForm job={job} onStarted={() => onOpenChange(false)} />
  </TitledDialog>
)

// Unmounted with the closed dialog, so every opening starts from the defaults and drops libraries deleted since
const RunJobForm = ({ job, onStarted }: { job: JobToStart; onStarted: () => void }) => {
  const { data: libraries = [] } = useLibraries()
  const start = useStartJobs()
  const [chosen, setChosen] = useState<LibraryChoice[]>([ALL])
  const [options, setOptions] = useState(job)

  const run = () =>
    start.mutate(
      {
        ...options,
        libraryIds: chosen.includes(ALL) ? null : chosen.filter(choice => choice !== ALL),
      },
      { onSuccess: onStarted }
    )

  return (
    <div className="flex flex-col gap-4">
      <OptionSelect<LibraryChoice, true>
        multiple
        title="Libraries"
        outerClassName="w-full"
        options={[
          { value: ALL, label: "All libraries" },
          ...libraries.map(library => ({ value: library.id, label: library.name })),
        ]}
        value={chosen}
        onChange={next => setChosen(previous => pick(previous, next))}
      />
      {options.type === "scan" && (
        <div className="flex min-h-8 items-center px-2.5 text-sm">
          <LabelledCheckbox
            label="Reanalyze every file"
            value={options.reanalyze}
            onChange={reanalyze => setOptions({ ...options, reanalyze })}
          />
        </div>
      )}
      {options.type === "auto-match" && (
        <div className="flex min-h-8 items-center px-2.5 text-sm">
          <LabelledCheckbox
            label="Match everything again"
            value={options.rematch}
            onChange={rematch => setOptions({ ...options, rematch })}
          />
        </div>
      )}
      <Button className="self-end" onPress={run} isDisabled={chosen.length === 0 || start.isPending}>
        <PlayIcon />
        Run
      </Button>
    </div>
  )
}
