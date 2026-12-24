import type { CapacitorConfig } from "@capacitor/cli"
import { APP_NAME } from "./src/const.ts"

const config: CapacitorConfig = {
  appId: "io.dewey.app",
  appName: APP_NAME,
  webDir: "dist",
  appendUserAgent: "Dewey",
  // An https page may not open ws:// sockets, which a self-hosted server without TLS only offers. http://localhost
  // still counts as a secure context, so OPFS and the other secure-only APIs keep working.
  server: { androidScheme: "http" },
  plugins: {
    // Its handler ignores the back button until the page listens, so the page turns it on once it does.
    App: { disableBackButtonHandler: true },
    // index.html asks for viewport-fit=cover. Capacitor only reads that once the page has painted and until then
    // keeps the page clear of the system bars, so without the hint the bottom bar jumps when it finds out.
    SystemBars: { initialViewportFitValueHint: "cover" },
  },
}

export default config
