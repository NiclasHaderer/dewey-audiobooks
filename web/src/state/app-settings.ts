import { create } from "zustand"
import { persist } from "zustand/middleware"
import { Api, AppSettings, isNetworkError } from "@dewey/client"
import { orOffline } from "@dewey/client/offline"
import { persistKey } from "@dewey/client/persistence"

interface StoredSettings {
  settings: AppSettings | null
  // Changed while the server could not take it. It wins over the server's copy until the server has it.
  unsynced: boolean
}

const useStoredSettings = create<StoredSettings>()(
  persist((): StoredSettings => ({ settings: null, unsynced: false }), {
    name: persistKey("app-settings"),
    version: 1,
  })
)

const send = async () => {
  const { settings, unsynced } = useStoredSettings.getState()
  if (!unsynced || !settings) return
  await Api.updateAppSettings(settings)
  // A newer change may have come in while this one was on its way.
  if (useStoredSettings.getState().settings === settings) useStoredSettings.setState({ unsynced: false })
}

// One write at a time, each sending the latest change, so the server cannot end up with an older one.
let sending: Promise<void> = Promise.resolve()
const flush = () => (sending = sending.catch(() => undefined).then(send))

export const wholeBookProgress = (settings: AppSettings | null | undefined) => settings?.wholeBookProgress ?? false

export const appSettings = {
  stored: () => useStoredSettings.getState().settings ?? undefined,

  subscribe: (onChange: () => void) => useStoredSettings.subscribe(onChange),

  // The pending change goes first, so the server's answer already has it.
  fetch: (): Promise<AppSettings> =>
    orOffline(async () => {
      await flush()
      const settings = await Api.getAppSettings()
      if (!useStoredSettings.getState().unsynced) useStoredSettings.setState({ settings })
      return useStoredSettings.getState().settings ?? settings
    }, appSettings.stored),

  // Offline the change waits for the server. One the server refuses is dropped, so the next fetch shows its copy.
  change: async (settings: AppSettings): Promise<void> => {
    useStoredSettings.setState({ settings, unsynced: true })
    try {
      await flush()
    } catch (error) {
      if (isNetworkError(error)) return
      if (useStoredSettings.getState().settings === settings) useStoredSettings.setState({ unsynced: false })
      throw error
    }
  },

  reset: () => {
    useStoredSettings.setState(useStoredSettings.getInitialState(), true)
    useStoredSettings.persist.clearStorage()
  },
}
