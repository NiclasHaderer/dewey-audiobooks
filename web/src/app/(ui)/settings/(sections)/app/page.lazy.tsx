import { cn } from "cn"
import { LucideIcon, MonitorIcon, MoonIcon, SunIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { Radio, RadioGroup } from "react-aria-components"
import type { AutoSleep } from "@dewey/client"
import { OptionSelect } from "@dewey/components/input/option-select"
import { SavedTimeBox } from "@dewey/components/input/time-input"
import { SettingsGroup, SettingsRow, SettingsSwitchRow } from "@dewey/components/settings/settings-group"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { continueListeningOptions } from "@dewey/lib/continue-listening"
import { SLEEP_MINUTES } from "@dewey/playback/playback-constants"
import { useAppSettings, useUpdateAppSettings } from "@dewey/queries/app-settings-queries"
import { useServerVersion } from "@dewey/queries/system-queries"
import { RELEASE } from "@dewey/release"
import { runtime, type Theme } from "@dewey/runtime"
import { autoSleep, continueListeningWeeks } from "@dewey/state/app-settings"
import { Accent, accents, preferences, usePreferences } from "@dewey/state/preferences"

const themeOptions: Record<Theme, { label: string; Icon: LucideIcon }> = {
  system: { label: "System", Icon: MonitorIcon },
  light: { label: "Light", Icon: SunIcon },
  dark: { label: "Dark", Icon: MoonIcon },
}

const Appearance = () => {
  const theme = usePreferences(state => state.theme)
  const accent = usePreferences(state => state.accent)
  return (
    <SettingsGroup title="Appearance">
      <SettingsRow label="Theme">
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
      </SettingsRow>
      <SettingsRow label="Accent color">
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
      </SettingsRow>
    </SettingsGroup>
  )
}

// The API takes any number of minutes, so one that is not offered is listed too, or the select could not show it
const sleepOptions = (minutes: number) =>
  [...new Set([...SLEEP_MINUTES, minutes])].sort((a, b) => a - b).map(value => ({ value, label: `${value} min` }))

const inlineControl = "bg-muted dark:bg-muted dark:hover:bg-muted text-foreground h-8 w-auto min-w-0 border-transparent"

const AutoSleepRow: FC<{ value: AutoSleep; onChange: (value: AutoSleep) => void }> = ({ value, onChange }) => {
  const { enabled, from, to, minutes } = value
  return (
    <div>
      <SettingsSwitchRow
        label="Automatic sleep timer"
        isOn={enabled}
        onChange={enabled => onChange({ ...value, enabled })}
      />
      {enabled ? (
        <div className="text-muted-foreground flex flex-wrap items-center gap-1.5 px-4 pb-3 text-sm">
          <OptionSelect
            title="Length of the sleep timer"
            aria-label="Length of the sleep timer"
            placeholderButtonClassName={inlineControl}
            options={sleepOptions(minutes)}
            value={minutes}
            onChange={minutes => onChange({ ...value, minutes })}
          />
          from
          <SavedTimeBox
            label="From"
            className={cn(inlineControl, "px-2")}
            value={from}
            onValue={from => onChange({ ...value, from })}
          />
          to
          <SavedTimeBox
            label="To"
            className={cn(inlineControl, "px-2")}
            value={to}
            onValue={to => onChange({ ...value, to })}
          />
        </div>
      ) : null}
    </div>
  )
}

const Playback = () => {
  const update = useUpdateAppSettings()
  return (
    <SettingsGroup title="Playback">
      <QueryView query={useAppSettings()}>
        {settings => {
          const weeks = continueListeningWeeks(settings)
          const sleep = autoSleep(settings)
          return (
            <>
              <SettingsSwitchRow
                label="Seek bar shows whole book"
                isOn={settings.wholeBookProgress}
                onChange={wholeBookProgress => update.mutate({ wholeBookProgress })}
              />
              <SettingsRow label="Show recent books for">
                {() => (
                  <OptionSelect
                    title="Show recent books for"
                    aria-label="Show recent books for"
                    hDir="right"
                    options={continueListeningOptions(weeks)}
                    value={weeks}
                    onChange={continueListeningWeeks => update.mutate({ continueListeningWeeks })}
                  />
                )}
              </SettingsRow>
              {runtime.canSleepAutomatically && sleep ? (
                <AutoSleepRow value={sleep} onChange={autoSleep => update.mutate({ autoSleep })} />
              ) : null}
            </>
          )
        }}
      </QueryView>
    </SettingsGroup>
  )
}

const Downloads = () => {
  const wifiOnly = usePreferences(state => state.downloadOnWifiOnly)
  return (
    <SettingsGroup title="Downloads">
      <SettingsSwitchRow label="Only on Wi-Fi" isOn={wifiOnly} onChange={preferences.setDownloadOnWifiOnly} />
    </SettingsGroup>
  )
}

const Version: FC<{ label: string; children: ReactNode }> = ({ label, children }) => (
  <SettingsRow label={label}>{() => <span className="text-muted-foreground text-sm">{children}</span>}</SettingsRow>
)

const Versions = () => {
  const server = useServerVersion()
  return (
    <SettingsGroup title="Versions">
      <Version label="This app">{RELEASE}</Version>
      <Version label="Server">{server.data?.release ?? (server.isError ? "Not reachable" : null)}</Version>
    </SettingsGroup>
  )
}

export const SettingsAppOutlet = () => (
  <SettingsSection title="App">
    <div className="mx-auto flex w-full max-w-3xl flex-col gap-8">
      <Appearance />
      <Playback />
      {runtime.canDownloadOnWifiOnly ? <Downloads /> : null}
      <Versions />
    </div>
  </SettingsSection>
)
