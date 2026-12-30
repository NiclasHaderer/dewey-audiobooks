export interface JobSchedule {
  nextScanAt: string | null
  scanCron: string | null
  timeZone: string
}
