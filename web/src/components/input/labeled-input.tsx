import { cn } from "cn"
import { ComponentProps, FC, KeyboardEvent, memo, ReactNode, RefObject, useEffect, useRef, useState } from "react"
import { FieldRow } from "@dewey/components/input/field-line"
import { InputGroup, InputGroupAddon, InputGroupInput } from "@dewey/components/ui/input-group"

export type LabeledInputProps = Omit<Omit<ComponentProps<"input">, "defaultValue">, "value"> & {
  label?: string | undefined
  leftIcon?: ReactNode | undefined
  rightIcon?: ReactNode | undefined
  labelClassName?: string | undefined
  defaultValue?: string | number | ReadonlyArray<string> | undefined | null
  value?: string | ReadonlyArray<string> | number | undefined | null
  wrapperClassName?: string | undefined
  touched?: boolean | undefined
  errors?: string[] | undefined
  hideError?: boolean | undefined
  inputRef?: RefObject<HTMLInputElement | null> | undefined
  preventSubmit?: boolean
  onValue?: (value: string) => void
  onEnter?: (event: KeyboardEvent<HTMLInputElement>) => void
}

export const LabeledInput: FC<LabeledInputProps> = memo(
  ({
    leftIcon,
    rightIcon,
    label,
    wrapperClassName,
    placeholder,
    labelClassName,
    defaultValue,
    className,
    preventSubmit = false,
    value,
    onValue,
    onEnter,
    onKeyDown,
    onChange,
    touched,
    errors,
    hideError = false,
    inputRef,
    ...props
  }) => {
    const ref = useRef<HTMLInputElement | null>(null)
    const [cursor, setCursor] = useState<number | null>(null)

    useEffect(() => {
      const input = ref.current
      if (input && cursor) input.setSelectionRange(cursor, cursor)
    }, [ref, cursor, value])

    return (
      <FieldRow
        label={label}
        labelClassName={labelClassName}
        wrapperClassName={wrapperClassName}
        errors={errors}
        showErrors={touched}
        hideError={hideError}
      >
        <InputGroup>
          {leftIcon ? <InputGroupAddon>{leftIcon}</InputGroupAddon> : null}
          <InputGroupInput
            onKeyDown={event => {
              if (event.key === "Enter") {
                if (preventSubmit) event.preventDefault()
                if (onEnter) onEnter(event)
              }
              if (onKeyDown) onKeyDown(event)
            }}
            onChange={event => {
              if (onValue) onValue(event.target.value)
              if (onChange) onChange(event)
              setCursor(event.target.selectionStart)
            }}
            placeholder={placeholder ?? label}
            defaultValue={defaultValue ?? undefined}
            value={value ?? undefined}
            {...props}
            ref={instance => {
              if (inputRef) inputRef.current = instance
              ref.current = instance
            }}
            className={cn(
              "max-sm:placeholder:text-foreground/30 sm:placeholder:text-[0.9em]",
              placeholder === undefined && "max-md:placeholder:opacity-0",
              className
            )}
          />
          {rightIcon ? <InputGroupAddon align="inline-end">{rightIcon}</InputGroupAddon> : null}
        </InputGroup>
      </FieldRow>
    )
  }
)
LabeledInput.displayName = "LabeledInput"
