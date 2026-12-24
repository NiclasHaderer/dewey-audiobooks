import { MotionValue, useMotionValueEvent } from "motion/react"
import { FC, useEffect, useRef } from "react"
import { useEvent } from "@dewey/hooks/use-event"

const LINGER_MS = 800
const MIN_LENGTH = 32
const CAPTURE = { capture: true, passive: true }

// Undefined when there is nothing to scroll.
const scrollThumb = ({ scrollTop, scrollHeight, clientHeight }: HTMLElement, rail: number) => {
  const distance = scrollHeight - clientHeight
  if (distance <= 1 || rail <= MIN_LENGTH) return undefined
  const length = Math.max(MIN_LENGTH, Math.round((clientHeight / scrollHeight) * rail))
  // iOS reports positions beyond both ends while it bounces.
  const progress = Math.min(1, Math.max(0, scrollTop / distance))
  return { length, offset: progress * (rail - length) }
}

// The browser draws a page's own scroll bar as part of the page, so it would travel across the screen with a slide. This
// one belongs to the pager and stays at the edge. It shows while the open page scrolls and fades out when a slide
// starts.
export const PageScrollBar: FC<{ pager: HTMLElement | null; x: MotionValue<number>; atRest: () => boolean }> = ({
  pager,
  x,
  atRest,
}) => {
  const rail = useRef<HTMLDivElement>(null)
  const thumb = useRef<HTMLDivElement>(null)
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined)

  const hide = () => {
    clearTimeout(timer.current)
    if (rail.current) rail.current.style.opacity = "0"
  }
  useEffect(() => () => clearTimeout(timer.current), [])
  useMotionValueEvent(x, "change", hide)
  useMotionValueEvent(x, "animationStart", hide)

  // Scroll events do not bubble, but they can be captured.
  useEvent(
    pager,
    "scroll",
    ({ target }) => {
      if (!(target instanceof HTMLElement) || target.tagName !== "MAIN" || target.closest("[data-inactive]")) return
      if (!rail.current || !thumb.current || !atRest()) return
      const top = target.querySelector<HTMLElement>("[data-top-bar]")?.offsetHeight ?? 0
      const geometry = scrollThumb(target, rail.current.offsetHeight - top)
      if (!geometry) return
      thumb.current.style.height = `${geometry.length}px`
      thumb.current.style.transform = `translateY(${top + geometry.offset}px)`
      rail.current.style.opacity = "1"
      clearTimeout(timer.current)
      timer.current = setTimeout(hide, LINGER_MS)
    },
    CAPTURE
  )

  return (
    <div
      aria-hidden
      ref={rail}
      style={{ opacity: 0 }}
      className="no-touch:hidden pointer-events-none absolute top-1 right-0.5 bottom-[calc(var(--bottom-height)+(--spacing(1)))] z-10 w-1 transition-opacity duration-150"
    >
      <div ref={thumb} className="bg-foreground/50 w-full rounded-full will-change-transform" />
    </div>
  )
}
