import { useLayoutEffect } from "react"
import { useLocation } from "wouter"
import { runtime } from "@dewey/runtime"
import { hasListScroll } from "@dewey/state/list-scroll"

const GIVE_UP_MS = 2_000

const positions = new Map<string, number>()

// Shows a new page from its top, and one the user comes back to where it was left. Some pages scroll in the area
// itself, others in their own <main>. Lists that scroll inside of that have a name in data-scroller.
export const usePagePosition = (area: HTMLElement | null) => {
  const page = runtime.navigation.usePageId()
  const [location] = useLocation()

  useLayoutEffect(() => {
    if (!area) return

    // The pager keeps its pages mounted, so they never lose their position.
    const scrollers = () => [area, ...area.querySelectorAll("main:not([data-pager-page] main)")]
    const lists = () => [...area.querySelectorAll<HTMLElement>("[data-scroller]:not([data-pager-page] *)")]
    const keyOf = (scroller: Element) => `${page} ${(scroller as HTMLElement).dataset.scroller ?? ""}`
    const show = (scroller: Element) => {
      const position = (page !== undefined && positions.get(keyOf(scroller))) || 0
      scroller.scrollTop = position
      return Math.abs(scroller.scrollTop - position) < 2
    }
    const giveUpAt = performance.now() + GIVE_UP_MS
    let frame: number | undefined

    // The content can still be loading, and until it is there the page is too short to scroll that far.
    const restore = () => {
      frame = undefined
      const restored = [scrollers().map(show).some(Boolean), ...lists().map(show)].every(Boolean)
      if (!restored && performance.now() < giveUpAt) frame = requestAnimationFrame(restore)
    }
    // Lists restore themselves.
    if (!hasListScroll(location)) restore()

    const stop = () => {
      if (frame !== undefined) cancelAnimationFrame(frame)
      frame = undefined
    }
    const onScroll = ({ target }: Event) => {
      if (page !== undefined && frame === undefined && [...scrollers(), ...lists()].includes(target as HTMLElement))
        positions.set(keyOf(target as HTMLElement), (target as HTMLElement).scrollTop)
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
