import { useLayoutEffect } from "react"
import { useLocation } from "wouter"
import { runtime } from "@dewey/runtime"
import { hasListScroll } from "@dewey/state/list-scroll"

const GIVE_UP_MS = 2_000

const positions = new Map<number, number>()

// Shows a new page from its top, and one the user comes back to where it was left. Some pages scroll in the area
// itself, others in their own <main>.
export const usePagePosition = (area: HTMLElement | null) => {
  const page = runtime.navigation.usePageId()
  const [location] = useLocation()

  useLayoutEffect(() => {
    if (!area) return

    // The pager keeps its pages mounted, so they never lose their position.
    const scrollers = () => [area, ...area.querySelectorAll("main:not([data-pager-page] main)")]
    const position = (page !== undefined && positions.get(page)) || 0
    const giveUpAt = performance.now() + GIVE_UP_MS
    let frame: number | undefined

    // The content can still be loading, and until it is there the page is too short to scroll that far.
    const restore = () => {
      frame = undefined
      for (const scroller of scrollers()) scroller.scrollTop = position
      const restored = scrollers().some(scroller => Math.abs(scroller.scrollTop - position) < 2)
      if (!restored && performance.now() < giveUpAt) frame = requestAnimationFrame(restore)
    }
    // Lists restore themselves.
    if (!hasListScroll(location)) restore()

    const stop = () => {
      if (frame !== undefined) cancelAnimationFrame(frame)
      frame = undefined
    }
    const onScroll = ({ target }: Event) => {
      if (page !== undefined && frame === undefined && scrollers().includes(target as HTMLElement))
        positions.set(page, (target as HTMLElement).scrollTop)
    }
    area.addEventListener("scroll", onScroll, { capture: true, passive: true })
    area.addEventListener("pointerdown", stop, { passive: true })
    return () => {
      stop()
      area.removeEventListener("scroll", onScroll, { capture: true })
      area.removeEventListener("pointerdown", stop)
    }
  }, [area, page, location])
}
