import { cn } from "cn"
import { CircleArrowDownIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { ImagePreview, LibrarySearchResult, NamedId, UUID } from "@dewey/client"
import { detailLabel } from "@dewey/components/detail/detail-layout"
import { CoverImage } from "@dewey/components/generic/cover-image"
import { PlaceholderKind } from "@dewey/components/generic/cover-placeholder"
import { Link } from "@dewey/components/link.tsx"
import { useBookDownload } from "@dewey/downloads"
import { entityHref } from "@dewey/lib/entity-href"
import { recentSearches } from "@dewey/state/recent-searches"

const Highlight: FC<{ text: string; query: string }> = ({ text, query }) => {
  const needle = query.trim().toLowerCase()
  const start = needle ? text.toLowerCase().indexOf(needle) : -1
  if (start === -1) return text
  const end = start + needle.length
  return (
    <>
      {text.slice(0, start)}
      <mark className="bg-transparent font-semibold text-inherit">{text.slice(start, end)}</mark>
      {text.slice(end)}
    </>
  )
}

const names = (people: NamedId[]) => people.map(person => person.name).join(", ")

const DownloadDot: FC<{ bookId: UUID }> = ({ bookId }) => {
  const entry = useBookDownload(bookId)
  if (entry?.state !== "ready") return null
  return <CircleArrowDownIcon aria-label="Downloaded" className="text-muted-foreground size-4 shrink-0" />
}

const ResultRow: FC<{
  href: string
  label: string
  query: string
  imageId: UUID | null
  preview?: ImagePreview | null
  kind?: PlaceholderKind
  subtitle?: string
  trailing?: ReactNode
  onClose: () => void
}> = ({ href, label, query, imageId, preview, kind = "cover", subtitle, trailing, onClose }) => {
  const shape = kind === "person" ? "rounded-full" : "rounded-md"
  return (
    <Link
      href={href}
      onClick={() => {
        recentSearches.add(query)
        onClose()
      }}
      aria-label={label}
      className="no-touch:hover:bg-foreground/5 focus-visible:bg-foreground/5 active:bg-foreground/5 flex items-center gap-3 rounded-lg px-2 py-1.5 outline-none"
    >
      <CoverImage
        id={imageId}
        preview={preview}
        kind={kind}
        className={cn("size-10 shrink-0 shadow-sm", shape)}
        iconClassName="size-4"
        alt=""
      />
      <span className="flex min-w-0 grow flex-col">
        <span className="truncate text-sm">
          <Highlight text={label} query={query} />
        </span>
        {subtitle ? <span className="text-muted-foreground/80 truncate text-xs">{subtitle}</span> : null}
      </span>
      {trailing}
    </Link>
  )
}

const Section: FC<{ title: string; children: ReactNode }> = ({ title, children }) => (
  <section className="flex flex-col">
    <h2 className={cn(detailLabel, "px-2 pt-3 pb-1.5")}>{title}</h2>
    {children}
  </section>
)

export const SearchResults: FC<{ search: LibrarySearchResult; query: string; onClose: () => void }> = ({
  search,
  query,
  onClose,
}) => {
  if (!search.books.length && !search.authors.length && !search.series.length) {
    return (
      <p className="text-muted-foreground px-2 py-8 text-center text-sm">
        No results for <span className="text-foreground font-medium">{query.trim()}</span>
      </p>
    )
  }

  return (
    <div className="flex flex-col gap-1">
      {search.books.length ? (
        <Section title="Books">
          {search.books.map(book => (
            <ResultRow
              key={book.id}
              href={entityHref("books", book.libraryId, book.id, book.title)}
              label={book.title}
              query={query}
              imageId={book.coverID}
              preview={book.coverPreview}
              subtitle={names(book.authors)}
              trailing={<DownloadDot bookId={book.id} />}
              onClose={onClose}
            />
          ))}
        </Section>
      ) : null}
      {search.authors.length ? (
        <Section title="Authors">
          {search.authors.map(author => (
            <ResultRow
              key={author.id}
              href={entityHref("authors", author.libraryId, author.id, author.name)}
              label={author.name}
              query={query}
              imageId={author.imageID}
              preview={author.imagePreview}
              kind="person"
              onClose={onClose}
            />
          ))}
        </Section>
      ) : null}
      {search.series.length ? (
        <Section title="Series">
          {search.series.map(series => (
            <ResultRow
              key={series.id}
              href={entityHref("series", series.libraryId, series.id, series.title)}
              label={series.title}
              query={query}
              imageId={series.bookCoverIDs[0] ?? null}
              preview={series.bookCoverPreviews?.[0]}
              subtitle={names(series.authors)}
              onClose={onClose}
            />
          ))}
        </Section>
      ) : null}
    </div>
  )
}
