import { ReactNode } from "react"
import { FieldRow, usePhoneField } from "@dewey/components/input/field-line"
import { OptionSelect, OptionSelectProps } from "@dewey/components/input/option-select"
import { useField } from "@dewey/hooks/use-form"

type SelectLineProps = {
  name: string
  label?: string | undefined
  icon?: ReactNode | undefined
  labelClassName?: string | undefined
  wrapperClassName?: string | undefined
}

export function SelectLine<T, MULTIPLE extends boolean = false>({
  wrapperClassName,
  labelClassName,
  label,
  icon,
  name,
  ...props
}: OptionSelectProps<T, MULTIPLE> & SelectLineProps) {
  const { value, touched, setValue, setTouched, errors } = useField<Record<string, unknown>, string>(name)
  const phone = usePhoneField()

  return (
    <FieldRow
      label={label}
      labelClassName={labelClassName}
      wrapperClassName={wrapperClassName}
      errors={errors}
      showErrors={touched}
    >
      <OptionSelect
        onBlur={() => setTouched(true)}
        {...props}
        leftIcon={phone ? undefined : icon}
        value={value as OptionSelectProps<T, MULTIPLE>["value"]}
        placeholderButtonClassName="w-full"
        placeholderClassName="w-full"
        outerClassName="w-full"
        onChange={v => {
          setValue(v)
          setTouched(true)
        }}
      />
    </FieldRow>
  )
}
