import { cn } from "cn"
import { useMotionValue } from "motion/react"
import { Children, FC, ReactNode, useEffect, useRef, useState } from "react"
import { useEvent } from "@dewey/hooks/use-event"
import { useSwipe } from "@dewey/hooks/use-swipe"
import { glide, useGlideStyle } from "@dewey/lib/glide"

const SETTLE = { stiffness: 700, damping: 53 }

const slide = (x: number) => ({ transform: `translateX(${x}px)` })

/**
 * Two columns for a narrow page. One is shown, and the other peeks in from the side and is reached by swiping.
 *
 * They are as high as the page, so scrolling down moves everything above them away. Their lists must only scroll while
 * the columns are data-filling the page, or they would take the scrolling that is meant for the page.
 */
export const SwipeColumns: FC<{ className?: string; children: [ReactNode, ReactNode] }> = ({ className, children }) => {
  const [element, setElement] = useState<HTMLDivElement | null>(null)
  const [index, setIndex] = useState(0)
  const [filling, setFilling] = useState(false)
  const x = useMotionValue(0)
  const track = useGlideStyle(x, slide)
  const origin = useRef(0)

  // How far the second column sticks out.
  const hidden = () => {
    const columns = element?.firstElementChild as HTMLElement | null
    const last = columns?.lastElementChild as HTMLElement | null
    return columns && last ? last.offsetLeft + last.offsetWidth - columns.clientWidth : 0
  }

  const show = (next: number) => {
    setIndex(next)
    void glide(x, -next * hidden(), SETTLE)
  }

  useEvent(window, "resize", () => x.jump(-index * hidden()))

  useEffect(() => {
    const page = element?.closest("main")
    if (!page) return
    const update = () => setFilling(page.scrollTop + page.clientHeight >= page.scrollHeight - 1)
    update()
    page.addEventListener("scroll", update, { passive: true })
    window.addEventListener("resize", update)
    return () => {
      page.removeEventListener("scroll", update)
      window.removeEventListener("resize", update)
    }
  }, [element])

  useSwipe(element, {
    canGo: direction => index + direction >= 0 && index + direction <= 1,
    onStart: () => {
      x.stop()
      origin.current = x.get()
    },
    onMove: offset => x.set(origin.current + offset),
    onRelease: direction => show(index + (direction ?? 0)),
  })

  return (
    <div
      ref={setElement}
      data-filling={filling ? "" : undefined}
      className={cn(
        "group/columns -mx-4 flex h-[calc(100%-(--spacing(14)))] shrink-0 touch-pan-y overflow-x-clip px-4",
        className
      )}
    >
      <div ref={track} className="relative flex min-w-0 grow gap-8 will-change-transform">
        {Children.map(children, (child, column) => (
          <section
            className="relative w-[88%] shrink-0"
            onFocus={() => {
              if (column !== index) show(column)
            }}
          >
            {child}
            {column === index ? null : (
              <button
                type="button"
                aria-hidden
                tabIndex={-1}
                className="absolute inset-0"
                onClick={() => show(column)}
              />
            )}
          </section>
        ))}
      </div>
    </div>
  )
}
