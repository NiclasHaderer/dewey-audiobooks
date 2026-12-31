import { cn } from "cn"
import { FC, useId } from "react"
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

  return (
    <FieldRow label={label} labelClassName={labelClassName} compound inline>
      <Checkbox aria-label={label} isSelected={value} onChange={setValue} />
    </FieldRow>
  )
}

/** The checkbox and its label as siblings, for a flex row that decides on height and padding. */
export const LabelledCheckbox: FC<{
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
