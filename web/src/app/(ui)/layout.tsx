import { cn } from "cn"
import { motion, MotionStyle, useMotionValue, useTransform } from "motion/react"
import { FC, ReactNode, useCallback, useEffect, useRef, useState } from "react"
import { DialogHost } from "@dewey/components/dialogs"
import { MobileTabBar } from "@dewey/components/menu/mobile-tab-bar"
import { SideMenuHost } from "@dewey/components/menu/side-menu"
import { AppBar } from "@dewey/components/menu/top-bar"
import { MiniPlayer } from "@dewey/components/mini-player"
import { RequireLogin } from "@dewey/components/require-login"
import { BookDownloadsProvider } from "@dewey/downloads"
import { useEvent } from "@dewey/hooks/use-event"
import { useFullscreenPlayer } from "@dewey/hooks/use-fullscreen-player"
import { useGlideStyle } from "@dewey/lib/glide"
import { PlaybackProvider } from "@dewey/playback"

const NAV_HEIGHT = 56
const MINI_SHRINK = 520

export const UiLayout: FC<{ children: ReactNode }> = ({ children }) => {
  const playerRef = useRef<HTMLDivElement>(null)
  const bottomRef = useRef<HTMLDivElement>(null)
  const player = useFullscreenPlayer()
  const [miniBottom, setMiniBottom] = useState(0)
  const bottomHeight = useMotionValue(0)
  const bottomHeightPx = useTransform(bottomHeight, height => `${height}px`)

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
              data-scroll-area
              style={{ "--bottom-height": bottomHeightPx } as MotionStyle}
              className="flex min-h-0 min-w-0 grow flex-col overflow-y-auto max-md:-mb-(--bottom-height) max-md:pb-(--bottom-height)"
            >
              {children}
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
