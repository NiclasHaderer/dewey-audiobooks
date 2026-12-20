import { registerPlugin, WebView } from "@capacitor/core"
import { BUILD_MANIFEST, BuildManifest } from "@dewey/const"
import { serverOrigin, serverUrl, webFetch } from "./server"
import { useSession } from "./session"

interface WebBuildPlugin {
  install: (options: { origin: string } & BuildManifest) => Promise<{ path: string }>
}

const WebBuild = registerPlugin<WebBuildPlugin>("WebBuild")

const manifest = (url: string): Promise<BuildManifest> =>
  webFetch(url, { cache: "no-store" }).then(response => response.json())

let installed: string | undefined

// The app starts on the pages it has on disk, so it opens without the server, and fetches the server's pages whenever
// they differ, so it never runs pages that do not match the server's API. The native side keeps the downloaded build as
// the one to start with, so a build the user put off is picked up on the next cold start anyway.
const check = async (onReady: (apply: () => void) => void) => {
  const origin = serverOrigin()
  if (!origin) return
  const [running, latest] = await Promise.all([
    manifest(`/${BUILD_MANIFEST}`),
    manifest(serverUrl(`/${BUILD_MANIFEST}`)),
  ])
  if (latest.version === running.version || latest.version === installed) return
  const { path } = await WebBuild.install({ origin, ...latest })
  installed = latest.version
  onReady(() => void WebView.setServerBasePath({ path }))
}

export const watchServerBuild = (onReady: (apply: () => void) => void) => {
  const checkQuietly = () => void check(onReady).catch(() => undefined)
  checkQuietly()
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") checkQuietly()
  })
  // The first start knows no server until the login names one.
  useSession.subscribe((session, previous) => {
    if (session.loggedIn && !previous.loggedIn) checkQuietly()
  })
}
