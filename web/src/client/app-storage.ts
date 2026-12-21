import { create } from "zustand"
import { persist, PersistOptions, PersistStorage, StorageValue } from "zustand/middleware"
import { persistKey } from "./persistence"

export interface StoredValues {
  getItem: (key: string) => string | null
  setItem: (key: string, value: string) => void
  removeItem: (key: string) => void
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

// Some stores are created before the runtime has loaded their values, so they are filled here.
export const openStorage = (storage: StoredValues) => {
  stored = storage
  storage.onExternalChange(key => void stores.get(key)?.persist.rehydrate())
  for (const store of stores.values()) void store.persist.rehydrate()
}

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
