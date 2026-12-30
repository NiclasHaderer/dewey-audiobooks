import { cn } from "cn"
import { LucideIcon, MonitorIcon, MoonIcon, SunIcon } from "lucide-react"
import { FC, ReactNode, useId } from "react"
import { Radio, RadioGroup } from "react-aria-components"
import { OptionSelect } from "@dewey/components/input/option-select"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { Switch } from "@dewey/components/ui/switch"
import { continueListeningOptions } from "@dewey/lib/continue-listening"
import { useAppSettings, useUpdateAppSettings } from "@dewey/queries/app-settings-queries"
import { useServerVersion } from "@dewey/queries/system-queries"
import { RELEASE } from "@dewey/release"
import { runtime, type Theme } from "@dewey/runtime"
import { continueListeningWeeks } from "@dewey/state/app-settings"
import { Accent, accents, preferences, usePreferences } from "@dewey/state/preferences"

const themeOptions: Record<Theme, { label: string; Icon: LucideIcon }> = {
  system: { label: "System", Icon: MonitorIcon },
  light: { label: "Light", Icon: SunIcon },
  dark: { label: "Dark", Icon: MoonIcon },
}

const Group: FC<{ title: string; children: ReactNode }> = ({ title, children }) => (
  <section className="flex flex-col gap-2">
    <h3 className="px-1 text-sm font-medium">{title}</h3>
    <div className="bg-card flex flex-col divide-y rounded-xl">{children}</div>
  </section>
)

const Row: FC<{
  label: string
  description?: string
  htmlFor?: string
  children: (labelId: string) => ReactNode
}> = ({ label, description, htmlFor, children }) => {
  const labelId = useId()
  const Text = htmlFor ? "label" : "div"
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-3 px-4 py-3">
      <Text
        id={labelId}
        htmlFor={htmlFor}
        className={cn("flex min-w-0 grow basis-48 flex-col gap-0.5", htmlFor && "cursor-pointer")}
      >
        <span className="text-sm font-medium">{label}</span>
        {description ? <span className="text-muted-foreground text-sm">{description}</span> : null}
      </Text>
      {children(labelId)}
    </div>
  )
}

const Appearance = () => {
  const theme = usePreferences(state => state.theme)
  const accent = usePreferences(state => state.accent)
  return (
    <Group title="Appearance">
      <Row label="Theme">
        {labelId => (
          <RadioGroup
            aria-labelledby={labelId}
            orientation="horizontal"
            value={theme}
            onChange={value => preferences.setTheme(value as Theme)}
            className="bg-muted mx-auto flex rounded-lg p-0.5"
          >
            {Object.entries(themeOptions).map(([value, { label, Icon }]) => (
              <Radio
                key={value}
                value={value}
                className="text-muted-foreground data-selected:bg-background data-selected:text-foreground data-focus-visible:ring-ring/50 flex h-8 cursor-pointer items-center gap-1.5 rounded-md px-3 text-sm font-medium transition-colors outline-none data-focus-visible:ring-3 data-selected:shadow-sm"
              >
                <Icon aria-hidden className="size-4" />
                {label}
              </Radio>
            ))}
          </RadioGroup>
        )}
      </Row>
      <Row label="Accent color">
        {labelId => (
          <RadioGroup
            aria-labelledby={labelId}
            orientation="horizontal"
            value={accent}
            onChange={value => preferences.setAccent(value as Accent)}
            className="mx-auto flex gap-2"
          >
            {accents.map(value => (
              <Radio
                key={value}
                value={value}
                aria-label={value}
                data-accent={value}
                className="bg-primary ring-offset-card data-selected:ring-foreground data-focus-visible:ring-ring size-7 cursor-pointer rounded-full ring-offset-2 transition-shadow outline-none data-focus-visible:ring-2 data-selected:ring-2"
              />
            ))}
          </RadioGroup>
        )}
      </Row>
    </Group>
  )
}

const Playback = () => {
  const update = useUpdateAppSettings()
  const wholeBookId = useId()
  return (
    <Group title="Playback">
      <QueryView query={useAppSettings()}>
        {settings => {
          const weeks = continueListeningWeeks(settings)
          return (
            <>
              <Row
                label="Whole book progress"
                description="The seek bar spans the whole book instead of the current chapter."
                htmlFor={wholeBookId}
              >
                {() => (
                  <Switch
                    id={wholeBookId}
                    isSelected={settings.wholeBookProgress}
                    onChange={wholeBookProgress => update.mutate({ wholeBookProgress })}
                  />
                )}
              </Row>
              <Row
                label="Keep in continue listening"
                description="Books you have not listened to for this long disappear from the list. Your position is kept."
              >
                {() => (
                  <OptionSelect
                    title="Keep in continue listening"
                    aria-label="Keep in continue listening"
                    hDir="right"
                    options={continueListeningOptions(weeks)}
                    value={weeks}
                    onChange={continueListeningWeeks => update.mutate({ continueListeningWeeks })}
                  />
                )}
              </Row>
            </>
          )
        }}
      </QueryView>
    </Group>
  )
}

const Downloads = () => {
  const wifiOnly = usePreferences(state => state.downloadOnWifiOnly)
  const wifiOnlyId = useId()
  return (
    <Group title="Downloads">
      <Row
        label="Only on Wi-Fi"
        description="Downloads wait while the phone uses mobile data or a metered hotspot."
        htmlFor={wifiOnlyId}
      >
        {() => <Switch id={wifiOnlyId} isSelected={wifiOnly} onChange={preferences.setDownloadOnWifiOnly} />}
      </Row>
    </Group>
  )
}

const Version: FC<{ label: string; children: ReactNode }> = ({ label, children }) => (
  <Row label={label}>{() => <span className="text-muted-foreground text-sm">{children}</span>}</Row>
)

const Versions = () => {
  const server = useServerVersion()
  return (
    <Group title="Versions">
      <Version label="This app">{RELEASE}</Version>
      <Version label="Server">{server.data?.release ?? (server.isError ? "Not reachable" : null)}</Version>
    </Group>
  )
}

export const SettingsAppOutlet = () => (
  <SettingsSection title="App">
    <div className="flex flex-col gap-8">
      <Appearance />
      <Playback />
      {runtime.canDownloadOnWifiOnly ? <Downloads /> : null}
      <Versions />
    </div>
  </SettingsSection>
)
