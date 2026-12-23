import { Capacitor } from "@capacitor/core"
import type { AppRuntime } from "./app-runtime"
import { nativeRuntime } from "./native/native-runtime"
import { webRuntime } from "./web/web-runtime"

export type { Host } from "./host"

export const runtime: AppRuntime = Capacitor.isNativePlatform() ? nativeRuntime : webRuntime
