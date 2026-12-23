export type DeviceKind = "app" | "phone" | "tablet" | "computer" | "unknown"

const DEWEY_APP = "Dewey app"

// Most browsers also carry the names of the ones they descend from, so the more specific name comes first
const APPS: [RegExp, string][] = [
  // Added to the WebView's own user agent by capacitor.config.ts
  [/ Dewey$/, DEWEY_APP],
  [/Edg/, "Edge"],
  [/OPR\//, "Opera"],
  [/Firefox\/|FxiOS\//, "Firefox"],
  [/Chrome\/|CriOS\//, "Chrome"],
  [/Safari\//, "Safari"],
]

const SYSTEMS: [RegExp, string, DeviceKind][] = [
  [/iPad/, "iPad", "tablet"],
  [/iPhone/, "iPhone", "phone"],
  [/Android.*Mobile/, "Android", "phone"],
  [/Android/, "Android", "tablet"],
  [/Windows/, "Windows", "computer"],
  [/Mac OS X/, "macOS", "computer"],
  [/CrOS/, "ChromeOS", "computer"],
  [/Linux/, "Linux", "computer"],
]

export const describeDevice = (userAgent: string | null): { name: string; kind: DeviceKind } => {
  if (!userAgent) return { name: "Unknown device", kind: "unknown" }
  const app = APPS.find(([pattern]) => pattern.test(userAgent))?.[1]
  const [, system, kind = "unknown"] = SYSTEMS.find(([pattern]) => pattern.test(userAgent)) ?? []
  return { name: [app, system].filter(Boolean).join(" on ") || userAgent, kind: app === DEWEY_APP ? "app" : kind }
}
