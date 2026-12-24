import { cn } from "cn"
import { FC, ReactNode } from "react"
import { Logo } from "@dewey/components/icons/logo"
import { Link } from "@dewey/components/link.tsx"
import { usePinned } from "@dewey/components/page-pager"
import { href } from "@dewey/hrefs"

export const MobileTopBar: FC<{
  children?: ReactNode
  backdrop?: ReactNode
  below?: ReactNode
  className?: string
  logo?: boolean
}> = ({ children, backdrop, below, className, logo = true }) => (
  // No blur on touch. The GPU of a phone would compute it again for every frame of a scroll or a page slide.
  <div
    ref={usePinned()}
    data-top-bar
    className={cn(
      "no-touch:backdrop-blur-xl sticky top-0 z-10 -mx-5 px-5 pt-4 pb-3 will-change-transform",
      !backdrop && "bg-background/75 touch:bg-background",
      className
    )}
  >
    {backdrop}
    {/* Fixed height, fitting the search input, so the logo stays put when switching tabs. */}
    <div className="relative flex h-12 items-center gap-3.5">
      {logo && (
        <Link href={href("/")} aria-label="Dewey home" className="shrink-0 outline-none md:hidden">
          <Logo className="h-8 w-auto" />
        </Link>
      )}
      {children}
    </div>
    {below}
  </div>
)
