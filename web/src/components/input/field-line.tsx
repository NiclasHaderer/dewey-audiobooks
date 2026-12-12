import { cn } from "cn"
import { FC, ReactNode } from "react"
import { InputError } from "@dewey/components/input/input-error"

/** Label column wide enough for "Current password", for forms that ask for it. */
export const WIDE_LABEL = "md:w-32 md:text-sm"

export const FieldGroup: FC<{ className?: string; children: ReactNode }> = ({ className, children }) => (
  <div className={cn("max-md:flex max-md:flex-col max-md:gap-3", className)}>{children}</div>
)

const FILLED = cn(
  "field-control:bg-card! field-control:ring-0! field-control:transition-colors",
  "field-control:[&:is(:focus-visible,:has(:focus-visible))]:bg-muted!",
  "field-control:min-h-10 field-control:rounded-xl",
  "[&_:is([data-slot=input-group-control],[data-slot=select-trigger],[data-slot=combobox-chips])]:px-4!",
  "[&_[data-slot=input-group-addon][data-align=inline-start]]:pl-4",
  "[&_[data-slot=input-group]:has(>[data-align=inline-start])>[data-slot=input-group-control]]:pl-1.5!"
)

export const FieldRow: FC<{
  label?: string | undefined
  labelClassName?: string | undefined
  wrapperClassName?: string | undefined
  errors?: string[] | undefined
  showErrors?: boolean | undefined
  hideError?: boolean | undefined
  compound?: boolean
  inline?: boolean
  children: ReactNode
}> = ({ label, labelClassName, wrapperClassName, errors, showErrors, hideError, compound, inline, children }) => {
  const Element = compound ? "div" : "label"
  const invalid = showErrors && !!errors?.length

  return (
    <div className={cn(!hideError && "md:pb-4")}>
      <Element
        className={cn(
          "block md:flex",
          compound && !inline ? "md:items-start" : "md:items-center",
          inline &&
            "max-md:bg-card max-md:flex max-md:items-center max-md:justify-between max-md:gap-3 max-md:rounded-xl max-md:px-4 max-md:py-2",
          FILLED,
          invalid && "field-control:bg-destructive/10!",
          wrapperClassName
        )}
      >
        {label && (
          <span
            className={cn(
              "md:w-28 md:shrink-0 md:px-2 md:whitespace-nowrap",
              compound && "md:leading-8",
              !inline && "max-md:text-muted-foreground max-md:block max-md:pb-1 max-md:text-xs",
              labelClassName
            )}
          >
            {label}
          </span>
        )}
        <div
          className={cn(
            "md:min-w-0 md:grow",
            inline && "md:bg-card flex md:h-10 md:items-center md:justify-end md:rounded-xl md:px-4"
          )}
        >
          {children}
        </div>
      </Element>
      {invalid && <span className="text-destructive block py-1 text-xs md:hidden">{errors[0]}</span>}
      {!hideError && (
        <div className="max-md:hidden">
          <InputError errors={errors} show={showErrors} />
        </div>
      )}
    </div>
  )
}
