// The service worker half of the Background Fetch declarations in background-fetch.d.ts, missing from TypeScript's
// lib.webworker for the same reason. Without the event map, addEventListener types these events as a plain Event.
interface BackgroundFetchEvent extends ExtendableEvent {
  readonly registration: BackgroundFetchRegistration
}

interface BackgroundFetchUpdateUIEvent extends BackgroundFetchEvent {
  updateUI(options?: BackgroundFetchUIOptions): Promise<void>
}

interface ServiceWorkerGlobalScopeEventMap {
  backgroundfetchsuccess: BackgroundFetchUpdateUIEvent
  backgroundfetchfail: BackgroundFetchUpdateUIEvent
  backgroundfetchabort: BackgroundFetchEvent
  backgroundfetchclick: BackgroundFetchEvent
}
