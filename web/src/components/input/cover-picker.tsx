import { cn } from "cn"
import { CheckIcon, UploadIcon } from "lucide-react"
import { FC, useRef, useState } from "react"
import { CoverPlaceholder, PlaceholderKind } from "@dewey/components/generic/cover-placeholder"
import { ResponsiveImage } from "@dewey/components/responsive-image"
import { useCoverSrc } from "@dewey/downloads"
import { toBase64 } from "@dewey/utils/utils"

export type CoverCandidate = { cover: string; label: string }

export const coverCandidates = <T extends { id: { provider: string } }>(
  results: T[] | undefined,
  url: (result: T) => string | null | undefined
): CoverCandidate[] =>
  (results ?? []).flatMap(result => {
    const cover = url(result)
    return cover ? [{ cover, label: result.id.provider }] : []
  })

const shape = (kind: PlaceholderKind) => (kind === "person" ? "rounded-full" : "rounded-md")

export const SelectedMark: FC = () => (
  <CheckIcon className="bg-primary text-primary-foreground absolute top-1 right-1 size-6 rounded-full p-1" />
)

export const CoverPreview: FC<{
  alt: string
  kind: PlaceholderKind
  value: string | null | undefined
  onPress: () => void
}> = ({ alt, kind, value, onPress }) => {
  const cover = useCoverSrc()
  const size = kind === "person" ? "size-52" : "size-52 lg:size-72"
  return (
    <div className="flex items-center justify-center">
      <button type="button" aria-label="Choose cover" onClick={onPress} className="cursor-pointer">
        {value ? (
          <ResponsiveImage
            className={cn(size, shape(kind), kind === "person" && "bg-cover")}
            src={cover(value) ?? ""}
            alt={alt}
          />
        ) : (
          <CoverPlaceholder kind={kind} className={cn(size, shape(kind))} />
        )}
      </button>
    </div>
  )
}

export const CoverThumb: FC<{ kind: PlaceholderKind; value: string }> = ({ kind, value }) => {
  const cover = useCoverSrc()
  return <img src={cover(value, "SMALL")} alt="" className={cn("size-16 object-cover", shape(kind))} />
}

export const CoverCandidates: FC<{
  kind: PlaceholderKind
  value: string | null | undefined
  onChange: (cover: string | null) => void
  own: CoverCandidate[]
  found: CoverCandidate[]
  loading: boolean
  onUpload: (cover: string) => void
}> = ({ kind, value, onChange, own, found, loading, onUpload }) => {
  const fileRef = useRef<HTMLInputElement>(null)
  const isNew = (candidate: CoverCandidate, i: number, list: CoverCandidate[]) =>
    list.findIndex(other => other.cover === candidate.cover) === i
  const ownUnique = own.filter(isNew)
  const foundUnique = found.filter(isNew).filter(candidate => !ownUnique.some(o => o.cover === candidate.cover))
  const tiles = (list: CoverCandidate[]) =>
    list.map(candidate => (
      <CandidateTile
        key={candidate.cover}
        kind={kind}
        candidate={candidate}
        selected={candidate.cover === value}
        onSelect={() => onChange(candidate.cover)}
      />
    ))
  const grid = "grid grid-cols-2 gap-3 p-1 sm:grid-cols-3 md:grid-cols-4"

  return (
    <div className="min-h-48 flex-1 overflow-y-auto">
      <div className={grid}>
        <button
          type="button"
          aria-pressed={!value}
          onClick={() => onChange(null)}
          className="group flex cursor-pointer flex-col items-center gap-1 text-sm"
        >
          <div className="relative aspect-square w-full">
            <CoverPlaceholder
              kind={kind}
              className={cn(
                "group-hover:ring-ring/50 size-full ring-offset-2 transition-shadow group-hover:ring-2",
                shape(kind),
                !value && "ring-primary group-hover:ring-primary ring-2"
              )}
            />
            {!value ? <SelectedMark /> : null}
          </div>
          <span className="text-muted-foreground">No cover</span>
        </button>
        {tiles(ownUnique)}
        <button
          type="button"
          onClick={() => fileRef.current?.click()}
          className={cn(
            "text-muted-foreground hover:bg-muted flex aspect-square cursor-pointer flex-col items-center justify-center gap-2 border-2 border-dashed transition-colors",
            shape(kind)
          )}
        >
          <UploadIcon className="size-6" />
          Upload image
        </button>
        <input
          className="hidden"
          ref={fileRef}
          type="file"
          accept="image/*"
          onChange={async event => {
            const file = event.target.files?.[0]
            if (file) onUpload(await toBase64(file))
            event.target.value = ""
          }}
        />
      </div>
      {loading || foundUnique.length > 0 ? (
        <div className={cn(grid, "mt-3")}>
          {loading
            ? new Array(4)
                .fill(null)
                .map((_, i) => <div key={i} className={cn("bg-muted aspect-square animate-pulse", shape(kind))} />)
            : tiles(foundUnique)}
        </div>
      ) : null}
    </div>
  )
}

const CandidateTile: FC<{
  kind: PlaceholderKind
  candidate: CoverCandidate
  selected: boolean
  onSelect: () => void
}> = ({ kind, candidate, selected, onSelect }) => {
  const cover = useCoverSrc()
  const [size, setSize] = useState<string | null>(null)
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={onSelect}
      className="group flex cursor-pointer flex-col items-center gap-1 text-sm"
    >
      <div className="relative aspect-square w-full">
        <img
          src={cover(candidate.cover)}
          alt={candidate.label}
          onLoad={event => setSize(`${event.currentTarget.naturalWidth}x${event.currentTarget.naturalHeight}`)}
          className={cn(
            "group-hover:ring-ring/50 size-full bg-black/12 ring-offset-2 transition-shadow group-hover:ring-2 dark:bg-black/45",
            kind === "person" ? "object-cover" : "object-contain",
            shape(kind),
            selected && "ring-primary group-hover:ring-primary ring-2"
          )}
        />
        {selected ? <SelectedMark /> : null}
      </div>
      <span className="text-muted-foreground capitalize">
        {candidate.label}
        {size ? ` - ${size}` : null}
      </span>
    </button>
  )
}
