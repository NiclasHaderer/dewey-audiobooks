import { cn } from "cn"
import { useContext } from "react"
import { MetadataAgentID } from "@dewey/client"
import { CoverPlaceholder, PlaceholderKind } from "@dewey/components/generic/cover-placeholder"
import { matchKey, SelectedMatch } from "@dewey/components/generic/match-review"
import { SelectedMark } from "@dewey/components/input/cover-picker"

export const MetadataResults = <T extends { id: MetadataAgentID }>({
  results,
  loading,
  onSelect,
  kind,
  title,
  subtitle,
  image,
}: {
  results: T[] | undefined
  loading: boolean
  onSelect: (result: T | null) => void
  kind: PlaceholderKind
  title: (result: T) => string | null
  subtitle: (result: T) => string | null
  image: (result: T) => string | null
}) => {
  const applied = useContext(SelectedMatch)
  const shape = kind === "person" ? "rounded-full" : "rounded-md"

  if (!loading && results?.length === 0) return <p className="text-muted-foreground mb-4">Nothing was found</p>
  return (
    <div className="mb-4 flex gap-3 overflow-x-auto p-1 pb-2 contain-inline-size">
      {loading
        ? new Array(4)
            .fill(null)
            .map((_, i) => <div key={i} className={cn("bg-muted size-28 shrink-0 animate-pulse", shape)} />)
        : results?.map(result => {
            const selected = applied === matchKey(result.id)
            const src = image(result)
            return (
              <button
                key={matchKey(result.id)}
                type="button"
                aria-pressed={selected}
                onClick={() => onSelect(selected ? null : result)}
                className="group flex w-28 shrink-0 cursor-pointer flex-col gap-1 text-left text-sm"
              >
                <div className="relative size-28">
                  {src ? (
                    <img
                      src={src}
                      alt={title(result) ?? "Cover"}
                      className={cn(
                        "group-hover:ring-ring/50 size-full bg-black/12 object-cover ring-offset-2 transition-shadow group-hover:ring-2 dark:bg-black/45",
                        shape,
                        selected && "ring-primary group-hover:ring-primary ring-2"
                      )}
                    />
                  ) : (
                    <CoverPlaceholder
                      kind={kind}
                      className={cn("size-full", shape, selected && "ring-primary ring-2 ring-offset-2")}
                    />
                  )}
                  {selected ? <SelectedMark /> : null}
                </div>
                <span className="line-clamp-2 font-medium">{title(result) || "Unknown"}</span>
                <span className="text-muted-foreground line-clamp-2">{subtitle(result)}</span>
                <span className="text-muted-foreground capitalize">{result.id.provider}</span>
              </button>
            )
          })}
    </div>
  )
}
