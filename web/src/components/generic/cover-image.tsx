import { cn } from "cn"
import { CSSProperties, FC, useLayoutEffect, useRef } from "react"
import { ImagePreview, ImageSize } from "@dewey/client"
import { CoverPlaceholder, PlaceholderKind } from "@dewey/components/generic/cover-placeholder"
import { useCoverSrc } from "@dewey/downloads"

const FADE_MS = 200

const LAYER = "absolute inset-0 size-full [object-fit:inherit]"

interface CoverImageProps {
  id: string | null | undefined
  // Missing for images the server has made no preview for, and in downloads stored before it sent them.
  preview?: ImagePreview | null
  alt: string
  size?: ImageSize
  kind?: PlaceholderKind
  className?: string
  iconClassName?: string
}

// Its blur takes the place of a cover until that is decoded, and then the cover fades in over it. A cover the browser
// still has in memory shows immediately, so going back to a page does not fade all of them in again.
const LoadedCover: FC<Omit<CoverImageProps, "kind" | "iconClassName"> & { id: string }> = ({
  id,
  preview,
  alt,
  size = "SMALL",
  className,
}) => {
  const cover = useCoverSrc()
  const src = cover(id, size)
  const small = cover(id, "SMALL")
  const image = useRef<HTMLImageElement>(null)
  const below = useRef<HTMLSpanElement>(null)
  const hasPreview = Boolean(preview)

  useLayoutEffect(() => {
    const img = image.current
    const placeholder = below.current
    if (!img || !placeholder) return
    // A broken image counts as complete too, but has no size.
    if (img.complete && img.naturalWidth) {
      placeholder.hidden = true
      return
    }
    const cleanup = new AbortController()
    const { signal } = cleanup
    img.style.opacity = "0"
    const show = () => {
      if (signal.aborted) return
      img.style.opacity = ""
      const fade = img.animate([{ opacity: 0 }, { opacity: 1 }], FADE_MS)
      // Covers can be transparent, so nothing may stay behind them.
      fade.onfinish = () => void (placeholder.hidden = true)
      signal.addEventListener("abort", () => fade.cancel())
    }
    // Not decode() alone, because that fails for a cover whose loading the browser has put off until it is near.
    // Only once, because src also changes when a download finishes, and then the same cover is already showing.
    img.addEventListener("load", () => void img.decode().then(show, show), { signal, once: true })
    // Without a blur, the alt text is all there is to see of a cover that fails to load.
    if (!hasPreview) img.addEventListener("error", show, { signal, once: true })
    return () => {
      cleanup.abort()
      img.style.opacity = ""
    }
  }, [hasPreview])

  return (
    <span
      style={preview ? ({ "--cover-ratio": `${preview.width} / ${preview.height}` } as CSSProperties) : undefined}
      className={cn("relative block overflow-hidden object-cover", preview && "aspect-(--cover-ratio)", className)}
    >
      <span ref={below} aria-hidden className={LAYER}>
        {preview ? <img src={preview.blur} alt="" className={LAYER} /> : null}
        {/* Without a preview the server may not be able to shrink the image, and then this would load all of it twice. */}
        {preview && small !== src ? <img src={small} alt="" className={LAYER} /> : null}
      </span>
      <img ref={image} loading="lazy" src={src} alt={alt} className="relative block size-full [object-fit:inherit]" />
    </span>
  )
}

export const CoverImage: FC<CoverImageProps> = ({ id, kind, iconClassName, ...cover }) =>
  id ? (
    <LoadedCover key={id} id={id} {...cover} />
  ) : (
    <CoverPlaceholder kind={kind} className={cn("aspect-square", cover.className)} iconClassName={iconClassName} />
  )
