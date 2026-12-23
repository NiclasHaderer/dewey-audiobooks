import { createJSONStorage } from "zustand/middleware"
import { persistKey } from "./persistence"

interface AppStorage {
  getItem: (key: string) => string | null
  setItem: (key: string, value: string) => void
  removeItem: (key: string) => void
}

declare global {
  interface Window {
    // Only in the app, which provides it before the page loads. See AppStorage.kt.
    appStorage?: Omit<AppStorage, "getItem"> & { getItem: (key: string) => string | undefined }
  }
}

const native = window.appStorage

export const appStorage: AppStorage = native
  ? {
      // Android's null arrives here as undefined.
      getItem: key => native.getItem(key) ?? null,
      setItem: (key, value) => native.setItem(key, value),
      removeItem: key => native.removeItem(key),
    }
  : localStorage

export const persisted = <S>(name: string) => ({
  name: persistKey(name),
  version: 1,
  storage: createJSONStorage<S>(() => appStorage),
})
