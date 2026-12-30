import { App } from "@capacitor/app"
import type { Navigation } from "../navigation"

const open = new Set<() => void>()

export const closeOnBack: Navigation["closeOnBack"] = close => {
  open.add(close)
  return () => void open.delete(close)
}

export const connectBackButton = async ({ canGoBack, back }: Navigation) => {
  await App.addListener("backButton", () => {
    const closeNewest = [...open].at(-1)
    if (closeNewest) closeNewest()
    else if (canGoBack()) back()
    // Closing the app instead would stop the book before Android 12.
    else void App.minimizeApp()
  })
  await App.toggleBackButtonHandler({ enabled: true })
}
