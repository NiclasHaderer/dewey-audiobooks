import type { AutoSleepSettings } from "./auto-sleep-settings"

export interface AppSettings {
  autoSleep: AutoSleepSettings
  continueListeningWeeks: number
  wholeBookProgress: boolean
}
