import { forwardRef } from "react"
import { Series } from "@dewey/client"
import { GenericPreview } from "@dewey/components/generic/generic-preview.tsx"

interface SeriesPreviewProps extends Series {
  size?: "small" | "normal"
  className?: string
}

export const SeriesPreview = forwardRef<HTMLDivElement, SeriesPreviewProps>(
  ({ size = "normal", className = "", ...series }, ref) => {
    return (
      <GenericPreview
        label={series.title}
        libraryId={series.libraryId}
        id={series.id}
        size={size}
        stackImageIds={series.bookCoverIDs}
        stackPreviews={series.bookCoverPreviews}
        type="series"
        ref={ref}
        className={className}
      />
    )
  }
)
