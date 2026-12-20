import { cleanupOutdatedCaches, createHandlerBoundToURL, precacheAndRoute } from "workbox-precaching"
import { NavigationRoute, registerRoute } from "workbox-routing"
import { APP_WORKER_PARAM } from "./client/app-worker-protocol"
import { handleApp } from "./client/app-worker.sw"
import { handleBackgroundDownloads } from "./downloads/background-downloads.sw"

declare const self: ServiceWorkerGlobalScope & { __WB_MANIFEST: (string | { url: string; revision: string | null })[] }

precacheAndRoute(self.__WB_MANIFEST)
cleanupOutdatedCaches()

// The app starts its pages from disk, switches builds and downloads books natively, so its worker serves no index.html,
// waits for no reload and fetches no books.
if (new URL(self.location.href).searchParams.has(APP_WORKER_PARAM)) {
  handleApp()
} else {
  // The API answers for itself: offline data comes from the downloads, never from a copy the worker kept.
  registerRoute(new NavigationRoute(createHandlerBoundToURL("/index.html"), { denylist: [/^\/api\//] }))

  self.addEventListener("message", (event: ExtendableMessageEvent) => {
    if ((event.data as { type?: string } | null)?.type === "SKIP_WAITING") void self.skipWaiting()
  })

  handleBackgroundDownloads()
}
