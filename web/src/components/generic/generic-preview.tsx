import { CheckIcon, ImageOffIcon, PlayIcon } from "lucide-react"
import { FC, forwardRef, ReactNode } from "react"
import { UUID } from "@dewey/client"
import { CoverProgress } from "@dewey/components/generic/cover-progress"
import { ContextMenuTarget } from "@dewey/components/generic/resource-actions"
import { Link } from "@dewey/components/link.tsx"
import { useCoverSrc } from "@dewey/downloads"
import { entityHref, EntityType } from "@dewey/lib/entity-href"
import { getSizing } from "@dewey/utils/responsive-sizing.ts"

interface GenericPreviewProps {
  id: UUID
  libraryId: UUID
  label: string
  subtitle?: ReactNode
  imageId?: UUID | null
  stackImageIds?: UUID[]
  type: EntityType
  size: "small" | "normal"
  round?: boolean
  className: string
  onPlay?: () => void
  progress?: number
  finished?: boolean
  badge?: ReactNode
  // Rendered over the cover.
  menu?: ReactNode
  // Wraps the cover link, so a right-click or long press on the cover opens a menu there.
  contextMenu?: (target: ContextMenuTarget) => ReactNode
}

const STACK_POSITIONS = ["size-[86%] bottom-0 left-0", "size-[86%] top-[7%] right-[7%]", "size-[86%] top-0 right-0"]
const STACK_DIMMING = ["", "brightness-[.75]", "brightness-[.55]"]
const STACK_PLACEHOLDER_BG = [
  "bg-black/12 dark:bg-black/45",
  "bg-black/9 dark:bg-black/35",
  "bg-black/6 dark:bg-black/25",
]

const CoverStack: FC<{ ids: UUID[]; alt: string }> = ({ ids, alt }) => {
  const cover = useCoverSrc()
  return (
    <>
      {[2, 1, 0].map(index =>
        ids[index] ? (
          <img
            key={index}
            className={`absolute rounded-lg object-cover shadow-md ring-1 ring-black/40 transition-[filter] duration-200 ${STACK_POSITIONS[index]} ${STACK_DIMMING[index]} ${
              index === 0 ? "group-hover:brightness-110 group-focus-visible:brightness-110" : ""
            }`}
            src={cover(ids[index])}
            alt={index === 0 ? alt : ""}
          />
        ) : (
          <div
            key={index}
            aria-hidden={index !== 0}
            className={`absolute rounded-lg shadow-[0_1px_5px_rgba(0,0,0,0.4)] ring-1 ring-black/5 dark:ring-white/10 ${STACK_POSITIONS[index]} ${STACK_PLACEHOLDER_BG[index]}`}
          >
            {index === 0 ? (
              <ImageOffIcon className="text-muted-foreground absolute top-1/2 left-1/2 h-6 w-6 -translate-x-1/2 -translate-y-1/2" />
            ) : null}
          </div>
        )
      )}
    </>
  )
}

export const GenericPreview = forwardRef<HTMLDivElement, GenericPreviewProps>(
  (
    {
      size,
      round = false,
      stackImageIds,
      className,
      subtitle,
      onPlay,
      progress,
      finished,
      badge,
      menu,
      contextMenu,
      ...item
    },
    ref
  ) => {
    const cover = useCoverSrc()
    const { containerClasses, widthClasses, heightClasses } = getSizing(size)
    const roundedClasses = round ? "rounded-full" : "rounded-xl"
    const labelCenter = round ? "text-center" : "text-left"
    const href = entityHref(item.type, item.libraryId, item.id, item.label)
    const stack = stackImageIds
    const imageId = item.imageId
    return (
      <div className={`${className} ${containerClasses}`} ref={ref}>
        <div className={`group relative w-full ${contextMenu ? "select-none [-webkit-touch-callout:none]" : ""}`}>
          {(contextMenu ?? (target => target))(
            <Link className="block focus-visible:outline-none" href={href} aria-label={item.label}>
              <div
                className={`${widthClasses} ${heightClasses} ${roundedClasses} relative transition-shadow duration-200 ${
                  stack
                    ? ""
                    : `group-hover:ring-primary group-focus-within:ring-primary group-focus-within:ring-2 group-hover:ring-2 ${
                        imageId
                          ? "bg-popover overflow-hidden shadow-md group-hover:shadow-xl group-focus-visible:shadow-xl"
                          : "overflow-hidden bg-black/12 shadow-[0_1px_5px_rgba(0,0,0,0.4)] dark:bg-black/45"
                      }`
                }`}
              >
                {stack ? (
                  <>
                    <CoverStack ids={stack} alt={item.label} />
                    <div
                      aria-hidden
                      className="ring-primary pointer-events-none absolute inset-0 rounded-xl opacity-0 ring-2 transition-opacity duration-200 group-focus-within:opacity-100 group-hover:opacity-100"
                    />
                  </>
                ) : imageId ? (
                  <img
                    className={`h-full w-full object-cover transition-[filter] duration-200 ${
                      onPlay ? "" : "group-hover:brightness-110 group-focus-visible:brightness-110"
                    }`}
                    src={cover(imageId)}
                    alt={item.label}
                  />
                ) : (
                  <ImageOffIcon className="text-muted-foreground absolute top-1/2 left-1/2 h-6 w-6 -translate-x-1/2 -translate-y-1/2" />
                )}
                {onPlay ? (
                  <div className="pointer-events-none absolute inset-0 bg-black/45 opacity-0 transition-opacity duration-200 group-focus-within:opacity-100 group-hover:opacity-100" />
                ) : null}
                {badge}
                {finished ? (
                  <div
                    aria-label="Played"
                    className="absolute top-0 right-0 flex size-8 items-center justify-center rounded-bl-lg bg-black/55 text-white/90 backdrop-blur-sm"
                  >
                    <CheckIcon className="size-3.5" strokeWidth={2.5} />
                  </div>
                ) : null}
                {progress !== undefined ? <CoverProgress fraction={progress} /> : null}
              </div>
            </Link>
          )}

          {onPlay ? (
            <button
              type="button"
              aria-label={`Play ${item.label}`}
              onClick={onPlay}
              className={`pointer-events-none absolute top-1/2 left-1/2 flex -translate-x-1/2 -translate-y-1/2 cursor-pointer items-center justify-center rounded-full bg-white/20 text-white opacity-0 shadow-lg ring-1 ring-white/30 backdrop-blur-md transition duration-200 group-hover:pointer-events-auto group-hover:opacity-100 hover:scale-110 hover:bg-white/30 focus-visible:pointer-events-auto focus-visible:opacity-100 focus-visible:outline-none ${
                size === "small" ? "size-11" : "size-14"
              }`}
            >
              <PlayIcon className="size-1/2 translate-x-[5%] fill-current" />
            </button>
          ) : null}
          {menu}
        </div>

        <Link
          href={href}
          tabIndex={-1}
          aria-hidden
          className={`${widthClasses} ${labelCenter} text-foreground block overflow-hidden pt-2 text-sm leading-tight font-medium text-ellipsis whitespace-nowrap hover:underline`}
        >
          {item.label}
        </Link>
        {subtitle === undefined ? null : (
          <span
            className={`${widthClasses} ${labelCenter} text-foreground block min-h-[1lh] overflow-hidden pt-0.5 text-xs leading-tight text-ellipsis whitespace-nowrap opacity-55`}
          >
            {subtitle}
          </span>
        )}
      </div>
    )
  }
)
