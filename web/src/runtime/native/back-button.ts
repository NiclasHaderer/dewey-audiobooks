import { App } from "@capacitor/app"
import type { Navigation } from "../navigation"

// Menus and sheets are not pages, so going back has to close them first. React Aria closes the one that gets an Escape.
// It goes to the popover, because a list of several choices takes an Escape as clearing them all.
const closeOverlay = () => {
  const overlay = [...document.querySelectorAll("[role=dialog], [role=alertdialog], [role=menu], [role=listbox]")]
    .filter(element => !element.closest("[data-exiting]"))
    .at(-1)
  const target = overlay?.closest("[data-trigger]") ?? overlay
  target?.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true, cancelable: true }))
  return overlay !== undefined
}

export const connectBackButton = async ({ canGoBack, back }: Navigation) => {
  await App.addListener("backButton", () => {
    if (closeOverlay()) return
    if (canGoBack()) back()
    // Closing the app instead would stop the book before Android 12.
    else void App.minimizeApp()
  })
  await App.toggleBackButtonHandler({ enabled: true })
}
