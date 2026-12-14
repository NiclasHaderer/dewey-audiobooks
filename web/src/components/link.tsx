import { ComponentProps, FC, useEffect } from "react"
import { Link as WouterLink } from "wouter"
import { prefetchRoute } from "@dewey/routes.tsx"

type PrefetchMode = "render" | "intent" | "none"

type LinkProps = ComponentProps<"a"> & {
  href: string
  replace?: boolean
  state?: unknown
  prefetch?: PrefetchMode
}

// A page mounts dozens of links at once, often in the frame a page slides in. One idle callback per link costs more to
// schedule than the prefetch itself, so they share one.
const pending = new Set<string>()

const prefetchWhenIdle = (href: string) => {
  if (pending.size === 0) {
    const flush = () => {
      for (const path of pending) prefetchRoute(path)
      pending.clear()
    }
    // Safari being slow again https://caniuse.com/requestidlecallback
    if ("requestIdleCallback" in window) requestIdleCallback(flush)
    else setTimeout(flush)
  }
  pending.add(href)
}

export const Link: FC<LinkProps> = ({ prefetch = "render", ...props }) => {
  useEffect(() => {
    if (prefetch === "render") prefetchWhenIdle(props.href)
  }, [prefetch, props.href])

  const prefetchOnIntent = () => {
    if (prefetch !== "none") prefetchRoute(props.href)
  }

  return (
    <WouterLink
      {...props}
      onPointerEnter={event => {
        props.onPointerEnter?.(event)
        prefetchOnIntent()
      }}
      onFocus={event => {
        props.onFocus?.(event)
        prefetchOnIntent()
      }}
    />
  )
}
