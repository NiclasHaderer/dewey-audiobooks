// https://wicg.github.io/background-fetch/ - not part of TypeScript's DOM libs.

interface BackgroundFetchUIOptions {
  title?: string
  icons?: { src: string; sizes?: string; type?: string }[]
}

interface BackgroundFetchOptions extends BackgroundFetchUIOptions {
  downloadTotal?: number
}

interface BackgroundFetchRecord {
  readonly request: Request
  readonly responseReady: Promise<Response>
}

interface BackgroundFetchRegistration extends EventTarget {
  readonly id: string
  readonly downloadTotal: number
  readonly downloaded: number
  readonly failureReason: "" | "aborted" | "bad-status" | "fetch-error" | "quota-exceeded" | "download-total-exceeded"
  abort(): Promise<boolean>
  matchAll(): Promise<BackgroundFetchRecord[]>
  addEventListener(type: "progress", listener: (this: BackgroundFetchRegistration, event: Event) => void): void
}

interface BackgroundFetchManager {
  fetch(
    id: string,
    requests: RequestInfo | RequestInfo[],
    options?: BackgroundFetchOptions
  ): Promise<BackgroundFetchRegistration>
  get(id: string): Promise<BackgroundFetchRegistration | undefined>
}

interface ServiceWorkerRegistration {
  readonly backgroundFetch?: BackgroundFetchManager
}
