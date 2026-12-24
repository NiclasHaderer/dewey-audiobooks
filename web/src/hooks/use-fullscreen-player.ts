import { MotionValue, useMotionValue } from "motion/react"
import { useEffect, useEffectEvent, useRef, useState } from "react"
import { useLocation, useSearch } from "wouter"
import { useEvent } from "@dewey/hooks/use-event"
import { glide } from "@dewey/lib/glide"
import { usePlayback } from "@dewey/playback"
import { runtime } from "@dewey/runtime"
import { withoutSearchParam } from "@dewey/utils/utils"

export const playerSpring = { stiffness: 420, damping: 38, mass: 0.8 } as const

const OPEN_FRACTION = 0.18
const OPEN_VELOCITY = 500

export interface FullscreenPlayerController {
  y: MotionValue<number>
  viewportWidth: number
  viewportHeight: number
  visible: boolean
  expanded: boolean
  open: () => void
  close: () => void
  drag: (offsetY: number) => void
  release: (offsetY: number, velocityY: number) => void
  settle: () => void
}

export const useFullscreenPlayer = (): FullscreenPlayerController => {
  const [viewportHeight, setViewportHeight] = useState(() => window.innerHeight)
  const [viewportWidth, setViewportWidth] = useState(() => window.innerWidth)
  const y = useMotionValue(viewportHeight)
  const [path, navigate] = useLocation()
  const search = useSearch()
  const hasTrack = usePlayback(s => !!s.book)

  const playerOpen = new URLSearchParams(search).has("player")
  const expanded = playerOpen && hasTrack
  const [visible, setVisible] = useState(expanded)
  if (expanded && !visible) setVisible(true)

  const restored = useRef(playerOpen)
  const pushed = useRef(false)
  const wasExpanded = useRef(expanded)

  useEvent(window, "resize", () => {
    setViewportWidth(window.innerWidth)
    setViewportHeight(window.innerHeight)
    if (expanded) return
    y.jump(window.innerHeight)
    // The slide that was stopped never arrives.
    setVisible(false)
  })

  const pathWithoutPlayer = () => withoutSearchParam(path, search, "player")

  useEffect(() => {
    if (!playerOpen) restored.current = false
  }, [playerOpen])

  const slideOut = () => void glide(y, viewportHeight, playerSpring).then(() => setVisible(false))
  const settle = () => (expanded ? void glide(y, 0, playerSpring) : slideOut())

  const onExpandedChange = useEffectEvent((expanded: boolean) => {
    if (wasExpanded.current === expanded) return
    wasExpanded.current = expanded
    if (expanded) {
      if (restored.current) y.set(0)
      else void glide(y, 0, playerSpring)
      restored.current = false
    } else {
      pushed.current = false
      slideOut()
    }
  })
  useEffect(() => onExpandedChange(expanded), [expanded])

  const open = () => {
    const params = new URLSearchParams(search)
    params.set("player", "open")
    pushed.current = true
    navigate(`${path}?${params}`)
  }

  const close = () => {
    if (pushed.current) {
      pushed.current = false
      runtime.navigation.back()
    } else {
      navigate(pathWithoutPlayer(), { replace: true })
    }
  }

  return {
    y,
    viewportWidth,
    viewportHeight,
    visible,
    expanded,
    open,
    close,
    drag: offsetY => {
      if (!visible) setVisible(true)
      y.stop()
      y.set(Math.min(viewportHeight, Math.max(0, viewportHeight + offsetY)))
    },
    release: (offsetY, velocityY) => {
      if (offsetY < -viewportHeight * OPEN_FRACTION || velocityY < -OPEN_VELOCITY) return open()
      slideOut()
    },
    settle,
  }
}
