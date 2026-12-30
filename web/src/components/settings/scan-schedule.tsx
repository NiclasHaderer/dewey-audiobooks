import { FC, useState } from "react"
import { JobSchedule } from "@dewey/client"
import { FieldGroup, FieldRow } from "@dewey/components/input/field-line"
import { LabeledInput } from "@dewey/components/input/labeled-input"
import { OptionSelect } from "@dewey/components/input/option-select"
import { TimeInput } from "@dewey/components/input/time-input"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { ScheduleFields, ScheduleType, toCron, toFields, WEEKDAYS } from "@dewey/lib/scan-schedule"
import { useJobSchedulePreview, useUpdateJobSchedule } from "@dewey/queries/system-queries"
import { formatDateTime } from "@dewey/utils/utils"

const TYPES: { value: ScheduleType; label: string }[] = [
  { value: "off", label: "Off" },
  { value: "daily", label: "Every day" },
  { value: "weekly", label: "Every week" },
  { value: "custom", label: "Custom" },
]

const DAYS = [1, 2, 3, 4, 5, 6, 0].map(day => ({ value: day, label: WEEKDAYS[day] }))

export const ScanScheduleDialog: FC<{
  schedule: JobSchedule
  isOpen: boolean
  onOpenChange: (open: boolean) => void
}> = ({ schedule, isOpen, onOpenChange }) => (
  <TitledDialog isOpen={isOpen} onOpenChange={onOpenChange} title="Scan schedule" className="sm:max-w-md">
    <ScanScheduleForm schedule={schedule} onSaved={() => onOpenChange(false)} />
  </TitledDialog>
)

const ScanScheduleForm: FC<{ schedule: JobSchedule; onSaved: () => void }> = ({ schedule, onSaved }) => {
  const [fields, setFields] = useState(() => toFields(schedule.scanCron))
  const update = useUpdateJobSchedule()
  const cron = toCron(fields)
  const { data: preview } = useJobSchedulePreview(cron)
  const timeZone = (
    <span title="The server's time zone" className="pr-2 text-xs font-normal">
      {schedule.timeZone}
    </span>
  )
  const change = (changed: Partial<ScheduleFields>) => setFields({ ...fields, ...changed })

  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={event => {
        event.preventDefault()
        update.mutate({ scanCron: cron }, { onSuccess: onSaved })
      }}
    >
      <FieldGroup className="md:flex md:flex-col md:gap-3">
        <FieldRow label="Scan" hideError>
          <OptionSelect
            title="Scan"
            outerClassName="w-full"
            placeholderButtonClassName="w-full"
            options={TYPES}
            value={fields.type}
            // The custom field starts as what was picked before, which shows how it is written as a cron
            onChange={type => change({ type, cron: toCron(fields) || fields.cron })}
          />
        </FieldRow>
        {fields.type === "weekly" && (
          <FieldRow label="Day" hideError>
            <OptionSelect
              title="Day"
              outerClassName="w-full"
              placeholderButtonClassName="w-full"
              options={DAYS}
              value={fields.day}
              onChange={day => change({ day })}
            />
          </FieldRow>
        )}
        {(fields.type === "daily" || fields.type === "weekly") && (
          <TimeInput label="Time" rightIcon={timeZone} value={fields.time} onValue={time => change({ time })} />
        )}
        {fields.type === "custom" && (
          <LabeledInput
            label="Cron"
            placeholder="0 4 * * *"
            hideError
            spellCheck={false}
            autoCapitalize="none"
            className="font-mono"
            rightIcon={timeZone}
            value={fields.cron}
            onValue={cron => change({ cron })}
          />
        )}
      </FieldGroup>
      <div className="text-muted-foreground text-sm">
        {cron === null ? (
          <p>Changed files are still picked up while the server runs.</p>
        ) : (
          <p role="status">
            {preview?.nextScanAt === null ? (
              <span className="text-destructive">This never runs</span>
            ) : (
              <>Next run {preview?.nextScanAt ? formatDateTime(preview.nextScanAt) : "..."}</>
            )}
          </p>
        )}
      </div>
      <Button type="submit" className="self-end" isDisabled={update.isPending}>
        Save
      </Button>
    </form>
  )
}
