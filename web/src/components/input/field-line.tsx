import { cn } from "cn"
import { createContext, FC, ReactNode, useContext } from "react"
import { InputError } from "@dewey/components/input/input-error"
import { useBreakpoint } from "@dewey/hooks/use-media-query"

/** Label column wide enough for "Current password", for forms that ask for it. */
export const WIDE_LABEL = "w-32 text-sm"

const InGroup = createContext<"phone" | "desktop" | null>(null)

/** Whether this field is laid out for phones, with its label above it and no icons. */
export const usePhoneField = () => useContext(InGroup) === "phone"

export const FieldGroup: FC<{ className?: string; children: ReactNode }> = ({ className, children }) => {
  const isDesktop = useBreakpoint("md")
  return (
    <InGroup.Provider value={isDesktop ? "desktop" : "phone"}>
      <div className={cn(!isDesktop && "flex flex-col gap-3", className)}>{children}</div>
    </InGroup.Provider>
  )
}

const FILLED = cn(
  "[&_[data-slot=input-group]]:bg-card! [&_[data-slot=input-group]]:border-0 [&_[data-slot=input-group]]:ring-0! [&_[data-slot=input-group]]:focus-within:bg-muted! [&_[data-slot=input-group]]:transition-colors",
  "[&_[data-slot=select-trigger]]:bg-card! [&_[data-slot=select-trigger]]:border-0 [&_[data-slot=select-trigger]]:ring-0! [&_[data-slot=select-trigger]]:focus-visible:bg-muted! [&_[data-slot=select-trigger]]:transition-colors",
  "[&_[data-slot=combobox-chips]]:bg-card! [&_[data-slot=combobox-chips]]:border-0 [&_[data-slot=combobox-chips]]:ring-0! [&_[data-slot=combobox-chips]]:focus-within:bg-muted! [&_[data-slot=combobox-chips]]:transition-colors"
)

const PHONE = cn(
  "[&_[data-slot=input-group]]:h-10 [&_[data-slot=input-group]]:rounded-xl [&_[data-slot=input-group-control]]:px-4!",
  "[&_[data-slot=select-trigger]]:h-10! [&_[data-slot=select-trigger]]:rounded-xl [&_[data-slot=select-trigger]]:px-4!",
  "[&_[data-slot=combobox-chips]]:min-h-10 [&_[data-slot=combobox-chips]]:rounded-xl [&_[data-slot=combobox-chips]]:px-4!"
)

const INVALID = cn(
  "[&_[data-slot=input-group]]:bg-destructive/10!",
  "[&_[data-slot=select-trigger]]:bg-destructive/10!",
  "[&_[data-slot=combobox-chips]]:bg-destructive/10!"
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
  const group = useContext(InGroup)
  const Element = compound ? "div" : "label"
  const invalid = showErrors && !!errors?.length

  if (group === "phone") {
    return (
      <div>
        <Element
          className={cn(
            "block",
            inline ? "bg-card flex items-center justify-between gap-3 rounded-xl px-4 py-2" : [FILLED, PHONE],
            invalid && INVALID
          )}
        >
          {label && <span className={cn(!inline && "text-muted-foreground block pb-1 text-xs")}>{label}</span>}
          {children}
        </Element>
        {invalid && <span className="text-destructive block py-1 text-xs">{errors[0]}</span>}
      </div>
    )
  }

  return (
    <div className={hideError ? undefined : "pb-4"}>
      <Element className={cn("flex", compound && !inline ? "items-start" : "items-center", wrapperClassName)}>
        {label ? (
          <div className={cn("shrink-0 px-2 whitespace-nowrap", compound && "leading-8", labelClassName)}>{label}</div>
        ) : null}
        <div
          className={cn(
            "min-w-0 grow",
            inline && "flex justify-end pr-1",
            group && FILLED,
            group && invalid && INVALID
          )}
        >
          {children}
        </div>
      </Element>
      {hideError ? null : <InputError errors={errors} show={showErrors} />}
    </div>
  )
}
