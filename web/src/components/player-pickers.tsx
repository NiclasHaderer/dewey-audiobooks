import { cn } from "cn"
import { CheckIcon, GaugeIcon, MoonIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { useShallow } from "zustand/react/shallow"
import { BottomSheet } from "@dewey/components/bottom-sheet"
import { SheetTrigger } from "@dewey/components/ui/sheet"
import { useOpenUntilBack } from "@dewey/hooks/use-close-on-back"
import { useNow } from "@dewey/hooks/use-now"
import { rowInteraction } from "@dewey/lib/interaction-styles"
import { playback, usePlayback } from "@dewey/playback"
import { SLEEP_MINUTES } from "@dewey/playback/playback-constants"
import { NO_SLEEP } from "@dewey/playback/playback-store"
import { toReadableTime } from "./track/track-time-format"
import { Button } from "./ui/button"

interface PickerOption {
  label: string
  active?: boolean
  separated?: boolean
  onSelect: () => void
}

const PickerRow: FC<{ option: PickerOption; onDone: () => void }> = ({ option, onDone }) => (
  <button
    type="button"
    onClick={() => {
      option.onSelect()
      onDone()
    }}
    aria-current={option.active ? "true" : undefined}
    className={cn(rowInteraction, "mx-2 flex h-12 items-center gap-3 rounded-lg px-3 text-left")}
  >
    <span className={cn("min-w-0 grow truncate text-sm", option.active ? "font-semibold" : "font-medium")}>
      {option.label}
    </span>
    {option.active ? <CheckIcon aria-hidden className="text-primary size-5 shrink-0" /> : null}
  </button>
)

const PickerSheet: FC<{
  title: string
  label: string
  ariaLabel: string
  icon: ReactNode
  active?: boolean
  options: PickerOption[]
}> = ({ title, label, ariaLabel, icon, active, options }) => {
  const { isOpen, onOpenChange: setIsOpen } = useOpenUntilBack()

  return (
    <SheetTrigger isOpen={isOpen} onOpenChange={setIsOpen}>
      <Button
        variant="ghost"
        aria-label={ariaLabel}
        className={cn("h-9 gap-1.5 rounded-full px-3 tabular-nums [&_svg]:stroke-[1.5]", active && "text-primary")}
      >
        {icon}
        {label}
      </Button>
      <BottomSheet title={title} onDismiss={() => setIsOpen(false)}>
        <div className="flex flex-col gap-1 pb-3">
          {options.map(option => (
            <div key={option.label} className="flex flex-col">
              {option.separated ? <div className="bg-border mx-4 my-2 h-px" /> : null}
              <PickerRow option={option} onDone={() => setIsOpen(false)} />
            </div>
          ))}
        </div>
      </BottomSheet>
    </SheetTrigger>
  )
}

export const SleepTimerPicker: FC = () => {
  const sleep = usePlayback(useShallow(s => s.sleep))
  const now = useNow(sleep.endsAt ? 1000 : null)
  // The countdown that clears the timer stands still while the device sleeps
  const isOver = sleep.endsAt !== null && sleep.endsAt <= now
  const { minutes, endsAt, afterChapter } = isOver ? NO_SLEEP : sleep

  const active = Boolean(endsAt) || afterChapter
  const remaining = endsAt ? Math.max(0, Math.round((endsAt - now) / 1000)) : 0
  const label = endsAt ? toReadableTime(remaining) : afterChapter ? "Chapter" : "Off"

  const options: PickerOption[] = [
    ...SLEEP_MINUTES.map(option => ({
      label: `${option} minutes`,
      active: minutes === option,
      onSelect: () => playback.sleepIn(option),
    })),
    { label: "End of chapter", active: afterChapter, onSelect: playback.sleepAfterChapter },
    ...(active ? [{ label: "Off", separated: true, onSelect: playback.cancelSleep }] : []),
  ]

  return (
    <PickerSheet
      title="Sleep timer"
      label={label}
      ariaLabel={active ? `Sleep timer, ${label}` : "Sleep timer off"}
      icon={<MoonIcon className="size-4" />}
      active={active}
      options={options}
    />
  )
}

const SPEEDS = [0.75, 1, 1.25, 1.5, 1.75, 2]

export const PlaybackSpeedPicker: FC = () => {
  const speed = usePlayback(s => s.speed)

  return (
    <PickerSheet
      title="Playback speed"
      label={`${speed}x`}
      ariaLabel={`Playback speed ${speed}x`}
      icon={<GaugeIcon className="size-4" />}
      active={speed !== 1}
      options={SPEEDS.map(option => ({
        label: `${option}x`,
        active: speed === option,
        onSelect: () => playback.setSpeed(option),
      }))}
    />
  )
}
