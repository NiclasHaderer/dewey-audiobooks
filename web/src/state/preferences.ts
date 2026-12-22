import { create } from "zustand"
import { persist } from "zustand/middleware"
import { persisted } from "./persisted"

export const themes = ["system", "light", "dark"] as const
export type Theme = (typeof themes)[number]

export const accents = ["rust", "blue", "green", "violet", "pink", "amber"] as const
export type Accent = (typeof accents)[number]

interface Preferences {
  volume: number
  playbackSpeed: number
  sideMenuCollapsed: boolean
  theme: Theme
  accent: Accent
  downloadOnWifiOnly: boolean
}

export const usePreferences = create<Preferences>()(
  persist(
    (): Preferences => ({
      volume: 1,
      playbackSpeed: 1,
      sideMenuCollapsed: false,
      theme: "system",
      accent: "rust",
      downloadOnWifiOnly: false,
    }),
    persisted("preferences")
  )
)

export const preferences = {
  setVolume: (volume: number) => usePreferences.setState({ volume }),
  setPlaybackSpeed: (playbackSpeed: number) => usePreferences.setState({ playbackSpeed }),
  toggleSideMenu: () => usePreferences.setState(state => ({ sideMenuCollapsed: !state.sideMenuCollapsed })),
  setTheme: (theme: Theme) => usePreferences.setState({ theme }),
  setAccent: (accent: Accent) => usePreferences.setState({ accent }),
  setDownloadOnWifiOnly: (downloadOnWifiOnly: boolean) => usePreferences.setState({ downloadOnWifiOnly }),
}

const applyAppearance = ({ theme, accent }: Preferences) => {
  document.documentElement.dataset.theme = theme
  document.documentElement.dataset.accent = accent
  document
    .querySelector('meta[name="theme-color"]')
    ?.setAttribute("content", getComputedStyle(document.body).backgroundColor)
}

/** index.html sets the same attributes before the first paint; this keeps them, and the browser bar, up to date. */
export const followAppearance = () => {
  applyAppearance(usePreferences.getState())
  usePreferences.subscribe((state, prev) => {
    if (state.theme !== prev.theme || state.accent !== prev.accent) applyAppearance(state)
  })
  // Chrome fires this before it restyles for the new scheme, so reading the background right away gets the old one.
  matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () =>
    requestAnimationFrame(() => applyAppearance(usePreferences.getState()))
  )
}
