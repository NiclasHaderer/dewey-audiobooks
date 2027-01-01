import { CalendarClockIcon } from "lucide-react"
import { useState } from "react"
import { ScanScheduleDialog } from "@dewey/components/settings/scan-schedule"
import { SettingsGroup, SettingsRow, SettingsSwitchRow } from "@dewey/components/settings/settings-group"
import { SettingsSection } from "@dewey/components/settings/settings-section"
import { QueryView } from "@dewey/components/status-page"
import { Button } from "@dewey/components/ui/button"
import { nextScan } from "@dewey/lib/scan-schedule"
import { useJobSchedule, useServerSettings, useUpdateServerSettings } from "@dewey/queries/system-queries"

const Accounts = () => {
  const update = useUpdateServerSettings()
  return (
    <SettingsGroup title="Accounts">
      <QueryView query={useServerSettings()}>
        {settings => (
          <SettingsSwitchRow
            label="Anyone can create an account"
            isOn={settings.allowNewSignups}
            onChange={allowNewSignups => update.mutate({ allowNewSignups })}
          />
        )}
      </QueryView>
    </SettingsGroup>
  )
}

const Libraries = () => {
  const [open, setOpen] = useState(false)
  return (
    <SettingsGroup title="Libraries">
      <QueryView query={useJobSchedule()}>
        {schedule => (
          <>
            <SettingsRow label="Scan schedule">
              {labelId => (
                <Button
                  variant="secondary"
                  size="sm"
                  className="font-normal"
                  aria-describedby={labelId}
                  onPress={() => setOpen(true)}
                >
                  <CalendarClockIcon />
                  {nextScan(schedule)}
                </Button>
              )}
            </SettingsRow>
            <ScanScheduleDialog schedule={schedule} isOpen={open} onOpenChange={setOpen} />
          </>
        )}
      </QueryView>
    </SettingsGroup>
  )
}

export const SettingsServerOutlet = () => (
  <SettingsSection title="Server">
    <div className="mx-auto flex w-full max-w-3xl flex-col gap-8">
      <Accounts />
      <Libraries />
    </div>
  </SettingsSection>
)
