import { cn } from "cn"
import { FC, ReactNode, useId } from "react"
import { DisabledHint } from "@dewey/components/input/disabled-hint"
import { Switch } from "@dewey/components/ui/switch"

export const SettingsGroup: FC<{ title: string; children: ReactNode }> = ({ title, children }) => (
  <section className="flex flex-col gap-2">
    <h3 className="px-1 text-sm font-medium">{title}</h3>
    <div className="bg-card flex flex-col divide-y rounded-xl">{children}</div>
  </section>
)

export const SettingsRow: FC<{
  label: string
  htmlFor?: string
  children: (labelId: string) => ReactNode
}> = ({ label, htmlFor, children }) => {
  const labelId = useId()
  const Text = htmlFor ? "label" : "div"
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-3 px-4 py-3">
      <Text
        id={labelId}
        htmlFor={htmlFor}
        className={cn("min-w-0 grow text-sm font-medium", htmlFor && "cursor-pointer")}
      >
        {label}
      </Text>
      {children(labelId)}
    </div>
  )
}

export const SettingsSwitchRow: FC<{
  label: string
  isOn: boolean
  onChange: (isOn: boolean) => void
  disabledHint?: string
  children?: ReactNode
}> = ({ label, isOn, onChange, disabledHint, children }) => {
  const switchId = useId()
  return (
    <div>
      <SettingsRow label={label} htmlFor={switchId}>
        {() => <Switch id={switchId} isSelected={isOn} onChange={onChange} />}
      </SettingsRow>
      {children ? (
        <div className="relative mx-4 -mt-1 mb-3">
          <div className={cn("text-muted-foreground flex flex-wrap items-center gap-2 text-sm", !isOn && "opacity-50")}>
            {children}
          </div>
          {!isOn && disabledHint ? <DisabledHint>{disabledHint}</DisabledHint> : null}
        </div>
      ) : null}
    </div>
  )
}
