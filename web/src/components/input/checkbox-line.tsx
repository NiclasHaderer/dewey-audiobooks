import { FieldRow } from "@dewey/components/input/field-line"
import { Checkbox } from "@dewey/components/ui/checkbox"
import { useField } from "@dewey/hooks/use-form"

export function CheckboxLine({
  name,
  label,
  labelClassName,
}: {
  name: string
  label: string
  labelClassName?: string | undefined
}) {
  const { value, setValue } = useField<Record<string, boolean>, string>(name)

  return <ControlledCheckboxLine label={label} labelClassName={labelClassName} value={value} onChange={setValue} />
}

export function ControlledCheckboxLine({
  label,
  labelClassName,
  value,
  onChange,
}: {
  label: string
  labelClassName?: string | undefined
  value: boolean
  onChange: (value: boolean) => void
}) {
  return (
    <FieldRow label={label} labelClassName={labelClassName} compound inline>
      <Checkbox aria-label={label} isSelected={value} onChange={onChange} />
    </FieldRow>
  )
}
