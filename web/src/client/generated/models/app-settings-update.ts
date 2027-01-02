import type { AutoSleepSettings } from "./auto-sleep-settings"
import type { MotionSensitivity } from "./motion-sensitivity"

export interface AppSettingsUpdate {
  autoSleep?: AutoSleepSettings
  continueListeningWeeks?: number
  motionSensitivity?: MotionSensitivity
  resetSleepOnActivity?: boolean
  wholeBookProgress?: boolean
}
