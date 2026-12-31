import type { AutoSleep } from "./auto-sleep"

export interface AppSettings {
  autoSleep: AutoSleep
  continueListeningWeeks: number
  wholeBookProgress: boolean
}
