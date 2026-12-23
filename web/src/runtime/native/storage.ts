import type { AppStorage } from "../app-runtime"

declare global {
  interface Window {
    // Only in the app, which provides it before the page loads. See AppStorage.kt.
    appStorage: Omit<AppStorage, "getItem"> & { getItem: (key: string) => string | undefined }
  }
}

export const nativeStorage: AppStorage = {
  // Android's null arrives here as undefined.
  getItem: key => window.appStorage.getItem(key) ?? null,
  setItem: (key, value) => window.appStorage.setItem(key, value),
  removeItem: key => window.appStorage.removeItem(key),
}
