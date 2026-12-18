import { Fragment, ReactNode } from "react"
import { LoadingCards } from "@dewey/components/loading-card"

export const MetadataResults = <T,>({
  results,
  loading,
  onSelect,
  title,
  description,
  image,
}: {
  results: T[] | undefined
  loading: boolean
  onSelect: (result: T) => void
  title: (result: T) => string | null
  description: (result: T) => string | null
  image?: (result: T) => ReactNode
}) => (
  <div className="min-h-48 flex-1 overflow-y-auto">
    {loading ? (
      <LoadingCards />
    ) : results?.length === 0 ? (
      <div>Nothing was found</div>
    ) : (
      results?.map((result, i) => (
        <Fragment key={i}>
          <div
            onClick={() => onSelect(result)}
            className="hover:bg-muted focus:bg-muted flex cursor-pointer items-stretch justify-between rounded-md p-2 transition-colors"
            tabIndex={0}
          >
            <div>
              <h3 className="pr-2 pb-2 text-xl">{title(result) || "Unknown"}</h3>
              <p className="line-clamp-4 pr-2">{description(result)}</p>
            </div>
            {image?.(result) ?? null}
          </div>
          {results.length - 1 !== i ? <hr className="border-border my-4" /> : null}
        </Fragment>
      ))
    )}
  </div>
)
