import { cn } from "cn"
import { GripVerticalIcon } from "lucide-react"
import { Reorder, useDragControls } from "motion/react"
import { FC, KeyboardEvent, useId, useState } from "react"
import { InputError } from "@dewey/components/input/input-error"
import { Checkbox } from "@dewey/components/ui/checkbox"
import { useField } from "@dewey/hooks/use-form"
import { moved, unique } from "@dewey/utils/utils"

type Named = { name: string }

const LabelledCheckbox: FC<{ label: string; value: boolean; onChange: (value: boolean) => void }> = ({
  label,
  value,
  onChange,
}) => {
  const id = useId()
  return (
    <>
      <Checkbox id={id} aria-label={label} isSelected={value} onChange={onChange} />
      <label
        htmlFor={id}
        className={cn("flex h-full min-w-0 grow cursor-pointer items-center pl-3", !value && "text-muted-foreground")}
      >
        <span className="truncate">{label}</span>
      </label>
    </>
  )
}

const STEPS: Record<string, number> = { ArrowUp: -1, ArrowDown: 1 }

const Row: FC<{
  name: string
  position: number
  count: number
  isSelected: boolean
  rank: number | null
  onToggle: (selected: boolean) => void
  onMove: (step: number) => void
}> = ({ name, position, count, isSelected, rank, onToggle, onMove }) => {
  const controls = useDragControls()
  const id = useId()

  const onKeyDown = (event: KeyboardEvent) => {
    const step = STEPS[event.key]
    if (!step) return
    event.preventDefault()
    onMove(step)
  }

  return (
    <Reorder.Item
      value={name}
      dragListener={false}
      dragControls={controls}
      whileDrag={{ scale: 1.02 }}
      className="bg-card relative flex h-11 items-center gap-1 rounded-xl pr-4 text-sm select-none"
    >
      <button
        type="button"
        aria-label={`Move ${name}, ${position} of ${count}`}
        aria-describedby={`${id}-help`}
        onPointerDown={event => controls.start(event)}
        onKeyDown={onKeyDown}
        className="text-muted-foreground hover:text-foreground focus-visible:ring-ring/50 flex h-full w-10 shrink-0 cursor-grab touch-none items-center justify-center rounded-xl outline-none focus-visible:ring-3 active:cursor-grabbing"
      >
        <GripVerticalIcon className="size-4" aria-hidden />
      </button>
      <span id={`${id}-help`} hidden>
        Drag, or press the up and down arrow keys
      </span>
      <LabelledCheckbox label={name} value={isSelected} onChange={onToggle} />
      {rank !== null && <span className="text-muted-foreground text-xs tabular-nums">{rank}</span>}
    </Reorder.Item>
  )
}

/** Things that are asked one after the other: ticked ones are used, from the top to the bottom. */
export function PriorityList({
  name,
  combineName,
  title,
  description,
  options,
}: {
  name: string
  combineName: string
  title: string
  description: string
  options: Named[]
}) {
  const { value, setValue, touched, setTouched, errors } = useField<Record<string, Named[]>, string>(name)
  const combine = useField<Record<string, boolean>, string>(combineName)
  const selected = value.map(entry => entry.name)
  // Unticked rows are not in the form, so the place they were dragged to is only known here
  const [arranged, setArranged] = useState(selected)
  const order = unique([...arranged, ...options.map(option => option.name)])

  const save = (order: string[], selected: string[]) => {
    setArranged(order)
    setValue(order.filter(name => selected.includes(name)).map(name => ({ name })))
    setTouched(true)
  }

  const move = (from: number, step: number) => {
    const to = from + step
    if (to >= 0 && to < order.length) save(moved(order, from, to), selected)
  }

  return (
    <section className="flex min-w-0 flex-col gap-2">
      <div>
        <h3 className="text-muted-foreground text-sm font-medium">{title}</h3>
        <p className="text-muted-foreground text-xs">{description}</p>
      </div>
      <Reorder.Group
        axis="y"
        aria-label={title}
        values={order}
        onReorder={order => save(order, selected)}
        className="flex flex-col gap-1.5"
      >
        {order.map((name, index) => (
          <Row
            key={name}
            name={name}
            position={index + 1}
            count={order.length}
            isSelected={selected.includes(name)}
            rank={selected.includes(name) && selected.length > 1 ? selected.indexOf(name) + 1 : null}
            onToggle={on => save(order, on ? [...selected, name] : selected.filter(other => other !== name))}
            onMove={step => move(index, step)}
          />
        ))}
      </Reorder.Group>
      {selected.length > 1 && (
        <div className="flex h-8 items-center px-3 text-sm">
          <LabelledCheckbox
            label="Fill missing metadata from the next scanner"
            value={combine.value}
            onChange={combine.setValue}
          />
        </div>
      )}
      <InputError errors={errors} show={touched} className="justify-start" />
    </section>
  )
}
