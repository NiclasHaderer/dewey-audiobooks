import { LucideIcon, MonitorIcon, MoonIcon, SunIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { Radio, RadioGroup } from "react-aria-components"
import type { AutoSleepSettings, MotionSensitivity } from "@dewey/client"
import { OptionSelect } from "@dewey/components/input/option-select"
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
import { formatTime } from "@dewey/utils/utils"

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

// The API takes more than what is offered here, so another value is listed too, or the select could not show it
const sleepOptions = (minutes: number) =>
  [...new Set([...SLEEP_MINUTES, minutes])].sort((a, b) => a - b).map(value => ({ value, label: `${value} min` }))

const HALF_HOURS = Array.from({ length: 48 }, (_, index) => {
  const hour = String(Math.floor(index / 2)).padStart(2, "0")
  return `${hour}:${index % 2 ? "30" : "00"}`
})

const timeOptions = (time: string) =>
  [...new Set([...HALF_HOURS, time])].sort().map(value => ({ value, label: formatTime(`2000-01-01T${value}`) }))

// The arrows are hidden so that the options of a row fit on one line of most phones. The row fades its options together,
// so a select does not fade once more by itself.
const inlineSelect = {
  outerClassName: "grow",
  placeholderClassName: "*:justify-center",
  placeholderButtonClassName:
    "bg-background dark:bg-background dark:hover:bg-background text-foreground h-8 min-w-0 border-transparent px-2.5 disabled:opacity-100 [&_svg]:hidden",
}

// The height is fixed up front because the list scrolls to the chosen time before the popover shrinks to the free space.
// 40dvh is what fits above or below a select in the middle of a phone held sideways.
const timeList = "max-h-[min(18rem,40dvh)]!"

const AutoSleepRow: FC<{ value: AutoSleepSettings; onChange: (value: AutoSleepSettings) => void }> = ({
  value,
  onChange,
}) => {
  const { enabled, from, to, minutes } = value
  return (
    <SettingsSwitchRow
      label="Automatic sleep timer"
      isOn={enabled}
      onChange={enabled => onChange({ ...value, enabled })}
      disabledHint="Turn on the sleep timer first."
    >
      <OptionSelect
        title="Length of the sleep timer"
        aria-label="Length of the sleep timer"
        {...inlineSelect}
        disabled={!enabled}
        options={sleepOptions(minutes)}
        value={minutes}
        onChange={minutes => onChange({ ...value, minutes })}
      />
      from
      <OptionSelect
        title="From"
        aria-label="From"
        {...inlineSelect}
        optionListClassName={timeList}
        disabled={!enabled}
        options={timeOptions(from)}
        value={from}
        onChange={from => onChange({ ...value, from })}
      />
      to
      <OptionSelect
        title="To"
        aria-label="To"
        {...inlineSelect}
        optionListClassName={timeList}
        disabled={!enabled}
        options={timeOptions(to)}
        value={to}
        onChange={to => onChange({ ...value, to })}
      />
    </SettingsSwitchRow>
  )
}

const sensitivityOptions: { value: MotionSensitivity; label: string }[] = [
  { value: "LOW", label: "Low" },
  { value: "MEDIUM", label: "Medium" },
  { value: "HIGH", label: "High" },
]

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
              {runtime.hasSleepTimerSettings && sleep ? (
                <AutoSleepRow value={sleep} onChange={autoSleep => update.mutate({ autoSleep })} />
              ) : null}
              {runtime.hasSleepTimerSettings ? (
                <SettingsSwitchRow
                  label="Restart sleep timer on activity"
                  isOn={settings.resetSleepOnActivity}
                  onChange={resetSleepOnActivity => update.mutate({ resetSleepOnActivity })}
                  disabledHint="Turn on the restart first."
                >
                  Motion sensitivity
                  <OptionSelect
                    title="Motion sensitivity"
                    aria-label="Motion sensitivity"
                    {...inlineSelect}
                    disabled={!settings.resetSleepOnActivity}
                    options={sensitivityOptions}
                    value={settings.motionSensitivity}
                    onChange={motionSensitivity => update.mutate({ motionSensitivity })}
                  />
                </SettingsSwitchRow>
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
