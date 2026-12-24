import { cn } from "cn"
import { motion, MotionStyle, useMotionValue, useTransform } from "motion/react"
import { FC, memo, ReactNode, useCallback, useEffect, useRef, useState } from "react"
import { DialogHost } from "@dewey/components/dialogs"
import { swipePages } from "@dewey/components/menu/library-nav"
import { MobileTabBar } from "@dewey/components/menu/mobile-tab-bar"
import { SideMenuHost } from "@dewey/components/menu/side-menu"
import { AppBar } from "@dewey/components/menu/top-bar"
import { MiniPlayer } from "@dewey/components/mini-player"
import { PagePager } from "@dewey/components/page-pager"
import { RequireLogin } from "@dewey/components/require-login"
import { BookDownloadsProvider } from "@dewey/downloads"
import { useActiveLibraryId } from "@dewey/hooks/use-current-library"
import { useEvent } from "@dewey/hooks/use-event"
import { useFullscreenPlayer } from "@dewey/hooks/use-fullscreen-player"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { usePagePosition } from "@dewey/hooks/use-page-position"
import { useGlideStyle } from "@dewey/lib/glide"
import { PlaybackProvider } from "@dewey/playback"

const NAV_HEIGHT = 56
const MINI_SHRINK = 520

// The layout renders again whenever the player opens or closes, which must not take the pages along.
const SwipeablePages: FC<{ children: ReactNode }> = memo(({ children }) => {
  const isDesktop = useBreakpoint("md")
  const libraryId = useActiveLibraryId()
  return <PagePager pages={isDesktop ? [] : swipePages(libraryId)}>{children}</PagePager>
})

export const UiLayout: FC<{ children: ReactNode }> = ({ children }) => {
  const playerRef = useRef<HTMLDivElement>(null)
  const bottomRef = useRef<HTMLDivElement>(null)
  // State, because the side menu mounts the area again when the window crosses the desktop width.
  const [area, setArea] = useState<HTMLElement | null>(null)
  const player = useFullscreenPlayer()
  const [miniBottom, setMiniBottom] = useState(0)
  const bottomHeight = useMotionValue(0)
  const bottomHeightPx = useTransform(bottomHeight, height => `${height}px`)

  usePagePosition(area)

  const measure = useCallback(() => {
    if (playerRef.current) setMiniBottom(playerRef.current.getBoundingClientRect().bottom)
    if (bottomRef.current) bottomHeight.set(bottomRef.current.offsetHeight)
  }, [bottomHeight])

  useEffect(() => {
    const observer = new ResizeObserver(measure)
    if (playerRef.current) observer.observe(playerRef.current)
    if (bottomRef.current) observer.observe(bottomRef.current)
    return () => observer.disconnect()
  }, [measure])

  useEvent(window, "resize", measure)

  // The player pushes the dock up from below and the tab bar out of the screen.
  const mini = useGlideStyle(
    player.y,
    useCallback(
      (y: number) => {
        const lift = Math.min(0, y - miniBottom)
        return { transform: `translateY(${lift}px) scaleY(${Math.max(0, 1 + lift / MINI_SHRINK)})` }
      },
      [miniBottom]
    )
  )
  const { viewportHeight } = player
  const nav = useGlideStyle(
    player.y,
    useCallback(
      (y: number) => {
        const progress = Math.min(1, Math.max(0, 1 - y / viewportHeight))
        return {
          transform: `translateY(${progress * NAV_HEIGHT}px) scale(${1 - 0.2 * progress})`,
          opacity: Math.max(0, 1 - progress / 0.6),
        }
      },
      [viewportHeight]
    )
  )

  return (
    <RequireLogin>
      <BookDownloadsProvider>
        <PlaybackProvider>
          <AppBar />
          <DialogHost />
          <SideMenuHost>
            <motion.div
              ref={setArea}
              data-scroll-area
              style={{ "--bottom-height": bottomHeightPx } as MotionStyle}
              className="relative flex min-h-0 min-w-0 grow flex-col overflow-y-auto max-md:-mb-(--bottom-height) max-md:pb-(--bottom-height)"
            >
              <SwipeablePages>{children}</SwipeablePages>
            </motion.div>
          </SideMenuHost>
          <div ref={bottomRef} className={cn("relative z-40 shrink-0", player.expanded && "pointer-events-none")}>
            <div ref={playerRef}>
              <div ref={mini} className="origin-bottom will-change-transform">
                <MiniPlayer player={player} />
              </div>
            </div>
            <div
              ref={nav}
              className="bg-card/60 touch:bg-card border-border/60 no-touch:backdrop-blur-xl origin-bottom border-t-[0.5px] pb-[env(safe-area-inset-bottom)] will-change-[transform,opacity] md:hidden"
            >
              <MobileTabBar />
            </div>
          </div>
        </PlaybackProvider>
      </BookDownloadsProvider>
    </RequireLogin>
  )
}
