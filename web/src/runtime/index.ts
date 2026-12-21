import type { AppRuntime } from "./app-runtime"
import { isNativeApp } from "./native-plugins"
import { nativeRuntime } from "./native-runtime"
import { webRuntime } from "./web-runtime"

export type { AppRuntime, PlayStates } from "./app-runtime"

export const runtime: AppRuntime = isNativeApp ? nativeRuntime : webRuntime
