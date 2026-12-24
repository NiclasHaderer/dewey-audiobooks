import { useQueryClient } from "@tanstack/react-query"
import { cn } from "cn"
import { MotionValue, motionValue, useMotionValue, useReducedMotion } from "motion/react"
import {
  createContext,
  FC,
  memo,
  ReactNode,
  startTransition,
  useCallback,
  useContext,
  useEffect,
  useEffectEvent,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
} from "react"
import { BaseLocationHook, Router, useLocation } from "wouter"
import { PageScrollBar } from "@dewey/components/page-scroll-bar"
import { useEvent } from "@dewey/hooks/use-event"
import { PageTitleContext, showTitle } from "@dewey/hooks/use-page-title"
import { Release, useSwipe } from "@dewey/hooks/use-swipe"
import { glide, useGlideStyle } from "@dewey/lib/glide"
import { runtime } from "@dewey/runtime"

const { navigate } = runtime.navigation

// A fast flick's velocity never overshoots.
const SETTLE = { stiffness: 700, damping: 53 } as const

// Keeps the layout, unlike Activity or display: none. Without it the virtual grids measure an empty screen, drop their
// items and lose the scroll position.
const HIDDEN = "invisible [content-visibility:hidden]"

const slideTrack = (x: number) => ({ transform: `translateX(${x}px)` })

const PinnedContext = createContext<{ x?: MotionValue<number>; style: typeof slideTrack }>({ style: slideTrack })

// Holds the element with this ref in place on the screen while its page slides.
export const usePinned = () => {
  const { x, style } = useContext(PinnedContext)
  return useGlideStyle(x, style)
}

interface PageProps {
  path: string
  slot: number
  active: boolean
  visible: boolean
  inert: boolean
  x: MotionValue<number>
  width: MotionValue<number>
  routes: ReactNode
}

const Page: FC<PageProps> = memo(({ path, slot, active, visible, inert, x, width, routes }) => {
  // The page renders the app's own routes, but at its path instead of the browser's, so it keeps showing the same
  // screen while the app is somewhere else.
  const useOwnPath = useCallback<BaseLocationHook>(() => [path, navigate], [path])

  // The contexts stay the same, because everything on the page would render again for each switch if they changed.
  const pinned = useMemo(() => ({ x, style: (x: number) => slideTrack(-(slot * width.get() + x)) }), [slot, width, x])
  const [title, setTitle] = useState<string>()
  useEffect(() => (active ? showTitle(title) : undefined), [active, title])

  return (
    <div
      inert={inert}
      data-pager-page
      data-inactive={active ? undefined : ""}
      style={{ left: `${slot * 100}%` }}
      className={cn(
        // During a slide the pinned header sticks out of main. If main could scroll sideways to it, useSwipe would leave
        // the next swipe to that scrolling.
        "touch:[&_main]:no-scrollbar absolute inset-y-0 flex w-full flex-col pb-(--bottom-height) [&_main]:[touch-action:pan-y_pinch-zoom] [&_main]:overflow-x-hidden",
        !visible && HIDDEN
      )}
    >
      <PageTitleContext value={setTitle}>
        <PinnedContext value={pinned}>
          <Router hook={useOwnPath}>{routes}</Router>
        </PinnedContext>
      </PageTitleContext>
    </div>
  )
})

const near = (a: number, b: number) => Math.abs(a - b) <= 1

const Pager: FC<{ pages: string[]; index: number; open: boolean; routes: ReactNode }> = ({
  pages,
  index,
  open,
  routes,
}) => {
  // Every mounted page would render again for each navigation if it followed the routes element, which is new each time
  // but always describes the same routes.
  const [stableRoutes] = useState(routes)
  const [element, setElement] = useState<HTMLElement | null>(null)
  const reducedMotion = useReducedMotion()
  // Reading innerWidth makes the browser bring all styles up to date first, which takes a whole frame right after a
  // page switch.
  const [width] = useState(() => motionValue(window.innerWidth))
  const x = useMotionValue(-index * width.get())
  const release = useRef<Release>(undefined)
  const browserAnimated = useRef(false)

  const [shown, setShown] = useState<{ index: number; open: boolean; leaving?: number }>({ index, open })
  if (shown.index !== index || shown.open !== open) {
    // Coming from a screen outside the pager, there is no page to slide away.
    const slides = open && shown.open
    setShown({ index, open, leaving: slides ? shown.index : undefined })
  }
  const { leaving } = shown
  const rest = () => setShown(current => (current.leaving === undefined ? current : { ...current, leaving: undefined }))

  // The neighbours follow once the slide is over, in an interruptible render. Mounting and drawing one takes longer than
  // a frame, on the main thread and on the GPU. Another library brings other neighbours, so those have to wait again.
  const paths = pages.join()
  const [settled, setSettled] = useState<{ paths: string; index: number }>()
  const settledIndex = settled?.paths === paths ? settled.index : -2
  useEffect(() => {
    if (leaving === undefined) startTransition(() => setSettled({ paths, index }))
  }, [leaving, index, paths])

  // A page that stays mounted never mounts again, which is when a query otherwise refetches what went stale.
  const queryClient = useQueryClient()
  useEffect(() => {
    if (!open || leaving !== undefined) return
    void queryClient.refetchQueries({ type: "active", stale: true }, { cancelRefetch: false })
  }, [open, index, leaving, queryClient])

  const [mounted, setMounted] = useState<ReadonlySet<string>>(new Set())
  const wanted = pages.filter((_, page) => page === index || near(page, settledIndex))
  if (wanted.some(path => !mounted.has(path)))
    setMounted(new Set([...mounted, ...wanted].filter(path => pages.includes(path))))

  // A chip can jump over several pages. The page it leaves then stands in for the neighbour, so the slide is always
  // one screen long.
  const jumped = leaving !== undefined && !near(leaving, index)
  const standIn = jumped ? index + Math.sign(leaving - index) : undefined

  // iOS Safari and Chrome on Android animate their edge-swipe Back themselves, and pages cannot turn that off. Sliding
  // the page in again on top would animate the same navigation twice.
  useEffect(() => {
    const onPopState = (event: PopStateEvent) => {
      browserAnimated.current = event.hasUAVisualTransition
      // The new location renders before any timer runs. Going back to the page the pager still holds changes no index,
      // so the flag would otherwise last until the next swipe.
      setTimeout(() => (browserAnimated.current = false))
    }
    window.addEventListener("popstate", onPopState, { capture: true })
    return () => window.removeEventListener("popstate", onPopState, { capture: true })
  }, [])

  const track = useGlideStyle(x, slideTrack)
  const settle = (velocity?: number) => glide(x, -index * width.get(), { ...SETTLE, velocity })

  const onIndexChange = useEffectEvent(() => {
    const velocity = release.current?.velocity
    release.current = undefined
    if (leaving === undefined || reducedMotion || browserAnimated.current) {
      x.jump(-index * width.get())
      rest()
      return
    }
    if (standIn !== undefined) x.jump(x.get() + (leaving - standIn) * width.get())
    void settle(velocity).then(rest)
  })
  // A layout effect, so a page that stands in for the neighbour never paints in its new place before the track moved.
  useLayoutEffect(() => onIndexChange(), [index])

  // The chip that was just activated is on the page being left. A layout effect, because the browser drops the focus as
  // soon as it draws that page as inert.
  useLayoutEffect(() => {
    if (leaving !== undefined || !element || !document.activeElement?.closest("[data-inactive]")) return
    element.querySelector<HTMLElement>("[aria-current=page]:not([data-inactive] *)")?.focus({ preventScroll: true })
  }, [leaving, element])

  useEvent(window, "resize", () => {
    width.jump(window.innerWidth)
    x.jump(-index * width.get())
    rest()
  })

  const origin = useRef(0)
  useSwipe(element, {
    canGo: direction => pages[index + direction] !== undefined,
    onStart: () => {
      x.stop()
      // The slide that was stopped never arrives. A page that stands in for the neighbour stays until the finger lets go,
      // because the real one may not be mounted yet.
      if (!jumped) rest()
      origin.current = x.get()
    },
    onMove: offset => x.set(origin.current + offset),
    onRelease: result => {
      if (!result.direction) return void settle(result.velocity).then(rest)
      release.current = result
      navigate(pages[index + result.direction])
    },
  })

  return (
    <div ref={setElement} className={cn("absolute inset-0 overflow-clip", !open && HIDDEN)}>
      <div ref={track} className="absolute inset-0 will-change-transform">
        {pages.map((path, page) => {
          if (!mounted.has(path)) return null
          const visible = page === index || page === leaving || (near(page, settledIndex) && page !== standIn)
          return (
            <Page
              key={path}
              path={path}
              slot={page === leaving && standIn !== undefined ? standIn : page}
              active={open && page === index}
              visible={visible}
              // Changing it restyles everything on the page, so the page being left waits for the end of the slide. A
              // hidden page needs none, because nothing on it can be reached.
              inert={visible && page !== index && page !== leaving}
              x={x}
              width={width}
              routes={stableRoutes}
            />
          )
        })}
      </div>
      <PageScrollBar pager={element} x={x} atRest={() => near(x.get(), -index * width.get())} />
    </div>
  )
}

// Shows the pages the user swipes between side by side and keeps them mounted, also while another screen is open, so
// going back finds them as they were left. Every other path renders its routes as usual.
export const PagePager: FC<{ pages: string[]; children: ReactNode }> = ({ pages, children }) => {
  const [pathname] = useLocation()
  const index = pages.indexOf(pathname)
  const open = index !== -1
  const [last, setLast] = useState(index)
  if (open && last !== index) setLast(index)

  return (
    <>
      {pages.length > 0 && last !== -1 ? (
        <Pager pages={pages} index={open ? index : last} open={open} routes={children} />
      ) : null}
      {open ? null : children}
    </>
  )
}
