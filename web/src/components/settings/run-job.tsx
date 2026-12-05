import { PlayIcon } from "lucide-react"
import { useState } from "react"
import { JobType, UUID } from "@dewey/client"
import { OptionSelect } from "@dewey/components/input/option-select"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { Checkbox } from "@dewey/components/ui/checkbox"
import { useLibraries } from "@dewey/queries/library-queries"
import { useStartJobs } from "@dewey/queries/system-queries"

const ALL = "all"

type LibraryChoice = UUID | typeof ALL

// Picking all libraries and picking single ones exclude each other, so whichever was picked last wins
const pick = (previous: LibraryChoice[], next: LibraryChoice[]): LibraryChoice[] => {
  const added = next.filter(choice => !previous.includes(choice))
  if (added.includes(ALL)) return [ALL]
  return next.length > 1 ? next.filter(choice => choice !== ALL) : next
}

export const RunJobDialog = ({
  type,
  label,
  isOpen,
  onOpenChange,
}: {
  type: JobType
  label: string
  isOpen: boolean
  onOpenChange: (open: boolean) => void
}) => {
  const { data: libraries = [] } = useLibraries()
  const start = useStartJobs()
  const [reanalyze, setReanalyze] = useState(false)
  const [chosen, setChosen] = useState<LibraryChoice[]>([ALL])

  const run = () =>
    start.mutate(
      {
        type,
        reanalyze: type === "SCAN" && reanalyze,
        libraryIds: chosen.includes(ALL) ? null : chosen.filter(choice => choice !== ALL),
      },
      { onSuccess: () => onOpenChange(false) }
    )

  return (
    <TitledDialog
      isOpen={isOpen}
      onOpenChange={onOpenChange}
      title={`Run ${label.toLowerCase()}`}
      className="sm:max-w-md"
    >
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
        {type === "SCAN" && (
          <div className="flex items-center gap-2 text-sm">
            <Checkbox aria-label="Reanalyze all files" isSelected={reanalyze} onChange={setReanalyze} />
            Reanalyze all files, not only new and changed ones
          </div>
        )}
        <Button className="self-end" onPress={run} isDisabled={chosen.length === 0 || start.isPending}>
          <PlayIcon />
          Run
        </Button>
      </div>
    </TitledDialog>
  )
}
