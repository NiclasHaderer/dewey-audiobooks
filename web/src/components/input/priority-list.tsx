import { cn } from "cn"
import { GripVerticalIcon } from "lucide-react"
import { Reorder, useDragControls } from "motion/react"
import { FC, KeyboardEvent, ReactNode, useEffect, useId, useState } from "react"
import { FieldRow } from "@dewey/components/input/field-line"
import { Checkbox } from "@dewey/components/ui/checkbox"
import { Tooltip, TooltipTrigger } from "@dewey/components/ui/tooltip"
import { useField } from "@dewey/hooks/use-form"
import { labelOf } from "@dewey/utils/label-of"
import { moved, unique } from "@dewey/utils/utils"

type Named = { name: string }
type Option = Named & { label: string }

const LabelledCheckbox: FC<{
  label: string
  value: boolean
  isDisabled?: boolean
  onChange: (value: boolean) => void
}> = ({ label, value, isDisabled = false, onChange }) => {
  const id = useId()
  return (
    <>
      <Checkbox id={id} aria-label={label} isSelected={value} isDisabled={isDisabled} onChange={onChange} />
      <label
        htmlFor={id}
        className={cn(
          "flex h-full min-w-0 grow items-center pl-3",
          isDisabled ? "cursor-not-allowed opacity-50" : "cursor-pointer",
          !value && "text-muted-foreground"
        )}
      >
        {label}
      </label>
    </>
  )
}

/** Covers a disabled row to explain it. Tooltips ignore touch, so a tap has to open and close it by hand. */
const DisabledHint: FC<{ children: string }> = ({ children }) => {
  const [isOpen, setIsOpen] = useState(false)

  useEffect(() => {
    if (!isOpen) return
    const close = () => setIsOpen(false)
    document.addEventListener("pointerdown", close)
    return () => document.removeEventListener("pointerdown", close)
  }, [isOpen])

  return (
    <TooltipTrigger isOpen={isOpen} onOpenChange={setIsOpen}>
      <button
        type="button"
        aria-label="Why is this disabled?"
        onClick={() => setIsOpen(true)}
        className="focus-visible:ring-ring/50 absolute inset-0 cursor-help rounded-xl outline-none focus-visible:ring-3"
      />
      <Tooltip>{children}</Tooltip>
    </TooltipTrigger>
  )
}

/** A checkbox that belongs to a list, shown below its rows. */
export const PriorityListCheckbox: FC<{ name: string; label: string; disabledHint?: string }> = ({
  name,
  label,
  disabledHint,
}) => {
  const { value, setValue } = useField<Record<string, boolean>, string>(name)
  return (
    <div className="relative flex min-h-8 items-center px-3 text-sm">
      <LabelledCheckbox label={label} value={value} isDisabled={!!disabledHint} onChange={setValue} />
      {disabledHint && <DisabledHint>{disabledHint}</DisabledHint>}
    </div>
  )
}

const STEPS: Record<string, number> = { ArrowUp: -1, ArrowDown: 1 }

const Row: FC<{
  name: string
  label: string
  position: number
  count: number
  isSelected: boolean
  rank: number | null
  onToggle: (selected: boolean) => void
  onMove: (step: number) => void
}> = ({ name, label, position, count, isSelected, rank, onToggle, onMove }) => {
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
        aria-label={`Move ${label},${position} of ${count}`}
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
      <LabelledCheckbox label={label} value={isSelected} onChange={onToggle} />
      {rank !== null && <span className="text-muted-foreground text-xs tabular-nums">{rank}</span>}
    </Reorder.Item>
  )
}

/** Things that are asked one after the other: ticked ones are used, from the top to the bottom. */
export function PriorityList({
  name,
  combineName,
  title,
  labelClassName,
  description,
  options,
  children,
}: {
  name: string
  combineName: string
  title: string
  labelClassName?: string
  description: string
  options: Option[]
  children?: ReactNode
}) {
  const { value, setValue, touched, setTouched, errors } = useField<Record<string, Named[]>, string>(name)
  const selected = value.map(entry => entry.name)
  const hasNext = selected.length > 1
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
    <FieldRow label={title} labelClassName={labelClassName} errors={errors} showErrors={touched} compound>
      <p className="text-muted-foreground text-xs max-md:pb-2 max-md:text-[0.6875rem] max-md:opacity-75 md:leading-8">
        {description}
      </p>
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
            label={labelOf(options, name)}
            position={index + 1}
            count={order.length}
            isSelected={selected.includes(name)}
            rank={selected.includes(name) && hasNext ? selected.indexOf(name) + 1 : null}
            onToggle={on => save(order, on ? [...selected, name] : selected.filter(other => other !== name))}
            onMove={step => move(index, step)}
          />
        ))}
      </Reorder.Group>
      <div className="mt-2 flex flex-col">
        <PriorityListCheckbox
          name={combineName}
          label="Fill missing metadata from the next scanner"
          {...(!hasNext && { disabledHint: "Tick at least two scanners to use this." })}
        />
        {children}
      </div>
    </FieldRow>
  )
}
