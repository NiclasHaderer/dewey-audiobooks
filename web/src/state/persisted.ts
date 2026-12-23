import { createJSONStorage } from "zustand/middleware"
import { persistKey } from "@dewey/client/persistence"
import { runtime } from "@dewey/runtime"

export const persisted = <S>(name: string) => ({
  name: persistKey(name),
  version: 1,
  storage: createJSONStorage<S>(() => runtime.storage),
})
