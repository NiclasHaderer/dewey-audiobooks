import { Capacitor } from "@capacitor/core"
import type { AppRuntime } from "./app-runtime"
import { nativeRuntime } from "./native/runtime"
import { webRuntime } from "./web/runtime"

export type { Theme } from "./app-runtime"
export type { Host } from "./host"
export type { Tab } from "./navigation"

export const runtime: AppRuntime = Capacitor.isNativePlatform() ? nativeRuntime : webRuntime
