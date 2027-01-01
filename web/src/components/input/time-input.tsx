import { parseTime, Time } from "@internationalized/date"
import { FC, ReactNode, useMemo } from "react"
import { DateInput, DateSegment, TimeField } from "react-aria-components"
import { FieldRow } from "@dewey/components/input/field-line"
import { InputGroup, InputGroupAddon } from "@dewey/components/ui/input-group"

/** The value is a time like "14:30", or empty when every part of it is deleted. */
export const TimeInput: FC<{
  label: string
  value: string
  onValue: (value: string) => void
  rightIcon?: ReactNode
}> = ({ label, value, onValue, rightIcon }) => {
  // The field starts over, and forgets a half typed time, whenever it gets another object
  const time = useMemo(() => (value === "" ? null : parseTime(value)), [value])

  return (
    <FieldRow label={label} hideError>
      <InputGroup className="focus-within:border-ring">
        <TimeField<Time>
          aria-label={label}
          data-slot="input-group-control"
          className="min-w-0 flex-1"
          value={time}
          onChange={time => onValue(time?.toString().slice(0, 5) ?? "")}
        >
          <DateInput className="flex text-base md:text-sm">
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
    </FieldRow>
  )
}
