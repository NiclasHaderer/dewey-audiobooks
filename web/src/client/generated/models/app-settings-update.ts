import type { AutoSleep } from "./auto-sleep"

export interface AppSettingsUpdate {
  autoSleep?: AutoSleep
  continueListeningWeeks?: number
  wholeBookProgress?: boolean
}
