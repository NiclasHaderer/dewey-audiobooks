import { FC, useEffect, useRef } from "react"
import { ImagePreview, UUID } from "@dewey/client"
import { useCoverSrc } from "@dewey/downloads"

const COARSE = 8
const SMOOTH = 64

const shrink = (source: CanvasImageSource, size: number) => {
  const canvas = document.createElement("canvas")
  canvas.width = canvas.height = size
  const context = canvas.getContext("2d")
  if (context) context.imageSmoothingQuality = "high"
  context?.drawImage(source, 0, 0, size, size)
  return canvas
}

// Blurred once by shrinking and stretching. A CSS blur looks the same, but the GPU computes it again for every frame in
// which the player around it moves.
export const BlurredCover: FC<{ id: UUID; preview: ImagePreview | null | undefined; className?: string }> = ({
  id,
  preview,
  className,
}) => {
  const canvas = useRef<HTMLCanvasElement>(null)
  const cover = useCoverSrc()
  const src = preview?.blur ?? cover(id, "SMALL")

  useEffect(() => {
    if (!src) return
    let stale = false
    const image = new Image()
    image.src = src
    image.decode().then(
      () => {
        const context = canvas.current?.getContext("2d")
        if (stale || !context) return
        context.imageSmoothingQuality = "high"
        context.clearRect(0, 0, SMOOTH, SMOOTH)
        context.drawImage(shrink(shrink(image, SMOOTH), COARSE), 0, 0, SMOOTH, SMOOTH)
      },
      () => {
        if (!stale) canvas.current?.getContext("2d")?.clearRect(0, 0, SMOOTH, SMOOTH)
      }
    )
    return () => {
      stale = true
    }
  }, [src])

  return <canvas ref={canvas} width={SMOOTH} height={SMOOTH} className={className} />
}
