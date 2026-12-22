import { isNativeApp } from "./server"

// When the app comes back after a while in the background, Android's WebView often shows nothing but its background.
// The page is still there and painted, but its first frame does not reach the screen, and as nothing in the page
// changes, no other frame follows. Any change brings the whole page back, so this changes one invisible pixel.
//
// Once is not enough, because a change that comes too early is lost the same way, and how early that is varies.
const REPAINTS_MS = [100, 300, 600, 1000, 1500, 2500]

export const repaintOnReturn = () => {
  if (!isNativeApp) return

  const pixel = document.createElement("div")
  pixel.ariaHidden = "true"
  pixel.style.cssText = "position:fixed;top:0;left:0;width:1px;height:1px;pointer-events:none"
  document.body.append(pixel)

  let changes = 0
  const repaint = () => (pixel.style.backgroundColor = changes++ % 2 ? "transparent" : "rgb(128 128 128 / 2%)")

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") REPAINTS_MS.forEach(delay => setTimeout(repaint, delay))
  })
}
