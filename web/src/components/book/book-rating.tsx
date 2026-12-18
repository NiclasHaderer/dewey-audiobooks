import { cn } from "cn"
import { StarIcon } from "lucide-react"
import { FC, useState } from "react"
import { Slider, SliderThumb, SliderTrack } from "react-aria-components"
import { Book } from "@dewey/client"
import { useSetBookRating } from "@dewey/queries/resource-queries"

const RATING_MAX = 5
const stars = Array.from({ length: RATING_MAX }, (_, index) => index)

const Stars: FC<{ value: number }> = ({ value }) => {
  const filled = (Math.min(Math.max(value, 0), RATING_MAX) / RATING_MAX) * 100
  return (
    <div aria-hidden className="relative">
      <div className="text-muted-foreground/35 flex">
        {stars.map(index => (
          <StarIcon key={index} className="size-4" />
        ))}
      </div>
      <div className="absolute inset-y-0 left-0 flex overflow-hidden text-amber-400" style={{ width: `${filled}%` }}>
        {stars.map(index => (
          <StarIcon key={index} className="size-4 shrink-0 fill-current" />
        ))}
      </div>
    </div>
  )
}

/** Tapping a star's left half rates half a star, its right half a whole one, and sliding to the far left clears it. */
export const UserRating: FC<{ book: Book; className?: string }> = ({ book, className }) => {
  const setRating = useSetBookRating()
  // Held until the saved rating has been read back, so the stars do not jump back in between
  const [local, setLocal] = useState<number>()
  const value = local ?? book.userRating ?? 0

  const save = (rating: number) =>
    setRating.mutate(
      { libraryId: book.libraryId, id: book.id, rating: rating || null },
      { onSettled: () => setLocal(undefined) }
    )

  return (
    <Slider
      aria-label="Your rating"
      minValue={0}
      maxValue={RATING_MAX}
      step={0.5}
      value={value}
      onChange={setLocal}
      onChangeEnd={save}
      className={cn("flex items-center", className)}
    >
      <div className="has-data-focus-visible:ring-ring/50 relative touch-none rounded-sm has-data-focus-visible:ring-3">
        <Stars value={value} />
        {/* A quarter star to the left, so rounding to the nearest half lands on the half that was tapped. The track
            itself sets an inline position: relative, so the wrapper does the positioning. */}
        <div className="absolute inset-y-0 right-1 -left-1">
          <SliderTrack className="size-full cursor-pointer">
            <SliderThumb className="top-1/2 h-full w-0 outline-none" />
          </SliderTrack>
        </div>
        {/* Out of the flow, so a centered rating centers its stars and not stars plus number */}
        {value ? (
          <span className="absolute top-0 left-full ml-2 text-sm leading-4 tabular-nums max-md:hidden">
            {value.toFixed(1)}
          </span>
        ) : null}
      </div>
    </Slider>
  )
}
