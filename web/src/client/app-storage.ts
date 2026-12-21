import { create } from "zustand"
import { persist, PersistOptions, PersistStorage, StorageValue } from "zustand/middleware"
import { persistKey } from "./persistence"

// Where the runtime keeps the page's persisted state. In the app it is native, so the player reads the server, the
// session and the settings while no page runs, and writes the resume point and renewed tokens there.
export interface StoredValues {
  getItem: (key: string) => string | null
  setItem: (key: string, value: string) => void
  removeItem: (key: string) => void
  // A value written by something other than the page.
  onExternalChange: (listener: (key: string) => void) => void
}

let stored: StoredValues | undefined

const values = () => {
  if (!stored) throw new Error("A store was read before openStorage")
  return stored
}

export const appStorage = {
  getItem: (key: string) => values().getItem(key),
  setItem: (key: string, value: string) => values().setItem(key, value),
}

// zustand's createJSONStorage takes its storage as the store is created, which is before the runtime has started.
const json = <P>(): PersistStorage<P> => ({
  getItem: name => {
    const value = values().getItem(name)
    return value === null ? null : (JSON.parse(value) as StorageValue<P>)
  },
  setItem: (name, value) => values().setItem(name, JSON.stringify(value)),
  removeItem: name => values().removeItem(name),
})

const stores = new Map<string, { persist: { rehydrate: () => unknown } }>()

// Stores the runtime's own modules create come before the runtime has loaded what they keep, so they wait for it here.
// The rest load after it and read their state as they are created.
export const openStorage = (storage: StoredValues) => {
  stored = storage
  storage.onExternalChange(key => void stores.get(key)?.persist.rehydrate())
  for (const store of stores.values()) void store.persist.rehydrate()
}

// A store persisted under the app's key for its name, which reads what was stored once the runtime has started.
export const persistedStore = <S, P = S>(
  name: string,
  initial: () => S,
  options: Omit<PersistOptions<S, P>, "name" | "storage" | "skipHydration"> & { version: number }
) => {
  const key = persistKey(name)
  const store = create<S>()(
    persist(initial, {
      ...options,
      name: key,
      storage: json<P>(),
      skipHydration: stored === undefined,
    })
  )
  stores.set(key, store)
  return store
}
