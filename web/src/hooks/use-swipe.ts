import { useEffect, useRef } from "react"

// Both screen edges belong to the system back gesture on iOS and Android.
const EDGE = 24
const DIRECTION_LOCK = 10
const COMMIT_FRACTION = 0.18
const FLICK_VELOCITY = 0.5
const END_RESISTANCE = 0.25

type Direction = 1 | -1

export interface Release {
  // The page to go to, relative to the current one. Undefined when the swipe was too short or there is none.
  direction: Direction | undefined
  // In pixels per second.
  velocity: number
}

interface SwipeHandlers {
  canGo: (direction: Direction) => boolean
  onStart: () => void
  onMove: (offset: number) => void
  onRelease: (release: Release) => void
}

// A swipe that starts in a horizontal scroller scrolls it instead of changing pages. scrollWidth and clientWidth are
// rounded separately, so a row that fits exactly can still report one pixel of overflow.
const isInsideHorizontalScroller = (target: EventTarget | null, boundary: HTMLElement) => {
  for (let node = target instanceof Element ? target : null; node && node !== boundary; node = node.parentElement) {
    const { overflowX } = getComputedStyle(node)
    if ((overflowX === "auto" || overflowX === "scroll") && node.scrollWidth > node.clientWidth + 1) return true
  }
  return false
}

// velocity is in pixels per millisecond.
const swipeDirection = (dx: number, velocity: number, width: number): Direction | undefined => {
  const flicked = Math.abs(velocity) >= FLICK_VELOCITY && Math.sign(velocity) === Math.sign(dx)
  if (Math.abs(dx) < width * COMMIT_FRACTION && !flicked) return undefined
  return dx > 0 ? -1 : 1
}

// Vertical scrollers in the element need touch-action pan-y, which leaves vertical scrolling to the browser and horizontal
// movement to this. It has no effect on the element itself, because touch-action stops at the nearest scroll container.
export const useSwipe = (element: HTMLElement | null, handlers: SwipeHandlers) => {
  const current = useRef(handlers)
  useEffect(() => {
    current.current = handlers
  })

  useEffect(() => {
    if (!element) return

    let start: { x: number; y: number } | null = null
    let last = { x: 0, time: 0 }
    let velocity = 0
    let horizontal: boolean | null = null

    const down = (event: PointerEvent) => {
      if (!event.isPrimary || event.pointerType !== "touch") return
      if (event.clientX < EDGE || event.clientX > window.innerWidth - EDGE) return
      if (isInsideHorizontalScroller(event.target, element)) return
      start = { x: event.clientX, y: event.clientY }
      last = { x: event.clientX, time: event.timeStamp }
      velocity = 0
      horizontal = null
    }

    const move = (event: PointerEvent) => {
      if (!start || !event.isPrimary) return
      const dx = event.clientX - start.x
      const dy = event.clientY - start.y
      if (horizontal === null) {
        if (Math.hypot(dx, dy) < DIRECTION_LOCK) return
        horizontal = Math.abs(dx) > Math.abs(dy)
        if (!horizontal) {
          start = null
          return
        }
        // pan-y keeps the browser from claiming the swipe, so it never sends pointercancel itself. Without one, React
        // Aria's usePress (on cover links, via Pressable) treats the swipe as a press and clicks the link on release,
        // and its long press would open the context menu mid-swipe. usePress listens on the document, so dispatching
        // there cancels the press without reaching the handlers on this element.
        element.ownerDocument.dispatchEvent(
          new PointerEvent("pointercancel", { pointerId: event.pointerId, pointerType: "touch", bubbles: true })
        )
        // Keeps pointerup coming when the finger slides off the edge of the screen; without it the page stays offset.
        element.setPointerCapture(event.pointerId)
        current.current.onStart()
      }
      const elapsed = event.timeStamp - last.time
      if (elapsed > 0) velocity = (event.clientX - last.x) / elapsed
      last = { x: event.clientX, time: event.timeStamp }
      current.current.onMove(current.current.canGo(dx > 0 ? -1 : 1) ? dx : dx * END_RESISTANCE)
    }

    const release = (direction: Direction | undefined) => {
      start = null
      current.current.onRelease({ direction, velocity: velocity * 1000 })
    }

    const up = (event: PointerEvent) => {
      if (!event.isPrimary) return
      if (!start || !horizontal) {
        start = null
        return
      }
      const direction = swipeDirection(event.clientX - start.x, velocity, element.offsetWidth)
      release(direction && current.current.canGo(direction) ? direction : undefined)
    }

    const cancel = (event: PointerEvent) => {
      if (!event.isPrimary) return
      if (start && horizontal) release(undefined)
      start = null
    }

    // Taking the capture makes the touched descendant lose its implicit one, and that event bubbles up here.
    const lostCapture = (event: PointerEvent) => {
      if (event.target === element) cancel(event)
    }

    element.addEventListener("pointerdown", down)
    element.addEventListener("pointermove", move)
    element.addEventListener("pointerup", up)
    element.addEventListener("pointercancel", cancel)
    element.addEventListener("lostpointercapture", lostCapture)
    return () => {
      element.removeEventListener("pointerdown", down)
      element.removeEventListener("pointermove", move)
      element.removeEventListener("pointerup", up)
      element.removeEventListener("pointercancel", cancel)
      element.removeEventListener("lostpointercapture", lostCapture)
    }
  }, [element])
}
