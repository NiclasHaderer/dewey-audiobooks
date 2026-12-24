import { cn } from "cn"
import { FC } from "react"
import { useLocation } from "wouter"
import { UUID } from "@dewey/client"
import { Link } from "@dewey/components/link.tsx"
import { isDestinationActive, libraryDestinations } from "@dewey/components/menu/library-nav"

// Scrolling during the commit would force a layout of the page that just mounted, in the frame it starts sliding in.
// A frame later that layout is already done.
const reveal = (chip: HTMLAnchorElement | null) => {
  if (!chip) return
  const frame = requestAnimationFrame(() => {
    // Not scrollIntoView, because it scrolls every ancestor. On a page beside the screen, where the pinned header
    // sticks out of main, that shifts the whole page sideways.
    const row = chip.parentElement
    if (!row) return
    const margin = parseFloat(getComputedStyle(row).scrollPaddingInlineStart) || 0
    const bounds = row.getBoundingClientRect()
    const { left, right } = chip.getBoundingClientRect()
    const before = Math.min(0, left - bounds.left - margin)
    const after = Math.max(0, right - bounds.right + margin)
    if (before || after) row.scrollBy({ left: before || after, behavior: "smooth" })
  })
  return () => cancelAnimationFrame(frame)
}

export const ResourceChips: FC<{ libraryId: UUID; className?: string }> = ({ libraryId, className }) => {
  const [pathname] = useLocation()
  const destinations = libraryDestinations(libraryId)

  return (
    <div className={cn("no-scrollbar flex scroll-px-4 gap-2 overflow-x-auto px-4 pb-2", className)}>
      {destinations.map(destination => {
        const { href, label } = destination
        const active = isDestinationActive(destination, pathname)
        return (
          <Link
            key={href}
            ref={active ? reveal : undefined}
            href={href}
            aria-current={active ? "page" : undefined}
            className={cn(
              "focus-visible:ring-ring/50 relative shrink-0 rounded-lg px-3.5 py-1.5 text-sm font-medium transition-[color,background-color,scale] outline-none [corner-shape:squircle] focus-visible:ring-3 active:scale-[0.98] active:duration-75",
              active
                ? "text-foreground"
                : "bg-muted text-muted-foreground no-touch:hover:bg-accent no-touch:hover:text-foreground"
            )}
          >
            {active ? <span className="bg-primary/18 absolute inset-0 rounded-lg [corner-shape:squircle]" /> : null}
            <span className="relative">{label}</span>
          </Link>
        )
      })}
    </div>
  )
}
