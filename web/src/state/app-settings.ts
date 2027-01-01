import { create } from "zustand"
import { persist } from "zustand/middleware"
import { Api, AppSettings, AppSettingsUpdate, AutoSleepSettings, isNetworkError } from "@dewey/client"
import { orOffline } from "@dewey/client/offline"
import { persisted } from "./persisted"

interface StoredSettings {
  settings: AppSettings | null
  // Changed while the server could not take it. It wins over the server's copy until the server has it.
  pending: AppSettingsUpdate | null
}

const useStoredSettings = create<StoredSettings>()(
  persist((): StoredSettings => ({ settings: null, pending: null }), persisted("app-settings"))
)

const send = async () => {
  const { pending } = useStoredSettings.getState()
  if (!pending) return
  const saved = await Api.updateAppSettings(pending)
  // A newer change may have come in while this one was on its way.
  const newer = useStoredSettings.getState().pending
  const stillPending = newer === pending ? null : newer
  useStoredSettings.setState({ settings: { ...saved, ...stillPending }, pending: stillPending })
}

// One write at a time, each sending the latest change, so the server cannot end up with an older one.
let sending: Promise<void> = Promise.resolve()
const flush = () => (sending = sending.catch(() => undefined).then(send))

export const wholeBookProgress = (settings: AppSettings | null | undefined) => settings?.wholeBookProgress ?? false

// Settings stored by an app or sent by a server from before these do not have them yet
export const continueListeningWeeks = (settings: AppSettings) => settings.continueListeningWeeks ?? 8
export const autoSleep = (settings: AppSettings): AutoSleepSettings | undefined => settings.autoSleep

export const appSettings = {
  stored: () => useStoredSettings.getState().settings ?? undefined,

  // Resolves once the server has the latest change or could not take it, for answers that depend on the settings.
  settled: (): Promise<void> => flush().catch(() => undefined),

  subscribe: (onChange: () => void) => useStoredSettings.subscribe(onChange),

  // The pending change goes first, so the server's answer already has it.
  fetch: (): Promise<AppSettings> =>
    orOffline(async () => {
      await flush()
      const settings = { ...(await Api.getAppSettings()), ...useStoredSettings.getState().pending }
      useStoredSettings.setState({ settings })
      return settings
    }, appSettings.stored),

  // Offline the change waits for the server. One the server refuses is dropped, so the next fetch shows its copy.
  change: async (update: AppSettingsUpdate): Promise<AppSettings | undefined> => {
    const { settings, pending } = useStoredSettings.getState()
    const merged = { ...pending, ...update }
    useStoredSettings.setState({ settings: settings && { ...settings, ...update }, pending: merged })
    try {
      await flush()
    } catch (error) {
      if (!isNetworkError(error)) {
        if (useStoredSettings.getState().pending === merged) useStoredSettings.setState({ pending: null })
        throw error
      }
    }
    return appSettings.stored()
  },

  reset: () => {
    useStoredSettings.setState(useStoredSettings.getInitialState(), true)
    useStoredSettings.persist.clearStorage()
  },
}
