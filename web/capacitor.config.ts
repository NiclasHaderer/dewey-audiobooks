import type { CapacitorConfig } from "@capacitor/cli"
import { APP_NAME } from "./src/app-name.ts"

const config: CapacitorConfig = {
  appId: "io.dewey.app",
  appName: APP_NAME,
  webDir: "dist",
  // An https page may not open ws:// sockets, which a self-hosted server without TLS only offers. http://localhost
  // still counts as a secure context, so OPFS and the other secure-only APIs keep working.
  server: { androidScheme: "http" },
  plugins: {
    CapacitorHttp: { enabled: true },
    CapacitorCookies: { enabled: true },
  },
}

export default config
