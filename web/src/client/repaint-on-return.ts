import { isNativeApp } from "./server"

// Android's WebView drops the painted page after 10 seconds in the background and has to paint it again when the app
// comes back. A bug in Chromium can lose that repaint, and the screen then stays empty until something in the page
// changes, so this changes one invisible pixel.
//
// The change waits for the next animation frame because Chromium only runs those once it is past the point where the
// repaint gets lost.
//
// WebView 161 has the fix, so this can go once the app requires that version:
// https://chromium.googlesource.com/chromium/src/+/78bfe14480d9e39ed44119cbe6e54a65c3483aab
export const repaintOnReturn = () => {
  if (!isNativeApp) return

  const pixel = document.createElement("div")
  pixel.ariaHidden = "true"
  pixel.style.cssText = "position:fixed;top:0;left:0;width:1px;height:1px;pointer-events:none"
  document.body.append(pixel)

  let changes = 0
  const repaint = () => {
    pixel.style.backgroundColor = changes++ % 2 ? "transparent" : "rgb(128 128 128 / 2%)"
  }

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") requestAnimationFrame(repaint)
  })
}
