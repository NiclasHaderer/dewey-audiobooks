import { parseTime, Time } from "@internationalized/date"
import { cn } from "cn"
import { FC, ReactNode, useEffectEvent, useLayoutEffect, useMemo, useRef, useState } from "react"
import { DateInput, DateSegment, TimeField } from "react-aria-components"
import { FieldRow } from "@dewey/components/input/field-line"
import { InputGroup, InputGroupAddon } from "@dewey/components/ui/input-group"

interface TimeInputProps {
  label: string
  value: string
  onValue: (value: string) => void
  rightIcon?: ReactNode
}

/** The value is a time like "14:30", or empty when every part of it is deleted. */
export const TimeBox: FC<TimeInputProps & { className?: string }> = ({
  label,
  value,
  onValue,
  rightIcon,
  className,
}) => {
  // The field starts over, and forgets a half typed time, whenever it gets another object
  const time = useMemo(() => (value === "" ? null : parseTime(value)), [value])

  return (
    <InputGroup className={cn("focus-within:border-ring", className)}>
      <TimeField<Time>
        aria-label={label}
        data-slot="input-group-control"
        className="min-w-0 flex-1"
        value={time}
        onChange={time => onValue(time?.toString().slice(0, 5) ?? "")}
      >
        <DateInput className="flex">
          {segment => (
            <DateSegment
              segment={segment}
              className="data-focused:bg-primary data-focused:text-primary-foreground data-placeholder:text-muted-foreground rounded-sm whitespace-pre tabular-nums outline-none data-[type=dayPeriod]:px-0.5 data-[type=hour]:px-0.5 data-[type=minute]:px-0.5"
            />
          )}
        </DateInput>
      </TimeField>
      {rightIcon && <InputGroupAddon align="inline-end">{rightIcon}</InputGroupAddon>}
    </InputGroup>
  )
}

/** Reports the time once the field is left. A time that is incomplete by then goes back to the value. */
export const SavedTimeBox: FC<Omit<TimeInputProps, "rightIcon"> & { className?: string }> = ({
  value,
  onValue,
  ...props
}) => {
  const [draft, setDraft] = useState<string | null>(null)
  const [visits, setVisits] = useState(0)
  const box = useRef<HTMLDivElement>(null)

  const save = () => {
    // Deleting "10" passes through a complete 1 o'clock, so only the field itself tells whether a part is missing
    const complete = !box.current?.querySelector("[data-placeholder]")
    if (complete && draft && draft !== value) onValue(draft)
  }

  // No blur arrives when Back closes the page while the field has focus
  const onLeave = useEffectEvent(save)
  useLayoutEffect(() => () => onLeave(), [])

  return (
    <div
      ref={box}
      className="contents"
      onBlur={event => {
        if (event.currentTarget.contains(event.relatedTarget)) return
        save()
        setDraft(null)
        setVisits(count => count + 1)
      }}
    >
      <TimeBox key={visits} {...props} value={draft ?? value} onValue={setDraft} />
    </div>
  )
}

export const TimeInput: FC<TimeInputProps> = props => (
  <FieldRow label={props.label} hideError>
    <TimeBox {...props} className="text-base md:text-sm" />
  </FieldRow>
)
