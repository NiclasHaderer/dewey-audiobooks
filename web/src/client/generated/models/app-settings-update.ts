import type { AutoSleepSettings } from "./auto-sleep-settings"

export interface AppSettingsUpdate {
  autoSleep?: AutoSleepSettings
  continueListeningWeeks?: number
  wholeBookProgress?: boolean
}
