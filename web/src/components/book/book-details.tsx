import { DetailList } from "@/components/detail/detail-list.tsx"
import { parseDate, pluralize } from "@/utils/utils.ts"
import { cn } from "cn"
import {
  BarcodeIcon,
  BuildingIcon,
  CalendarIcon,
  CheckIcon,
  CircleCheckIcon,
  CirclePlayIcon,
  ClockIcon,
  LanguagesIcon,
  LayersIcon,
  LucideIcon,
  MicIcon,
  StarIcon,
  TagsIcon,
  UserIcon,
} from "lucide-react"
import { FC, ReactNode, useState } from "react"
import { Radio, RadioGroup } from "react-aria-components"
import { Book, BookDetailed, UUID } from "@dewey/client"
import { BookActionsMenu, useBookActions, useOpenBookEdit } from "@dewey/components/book/book-actions"
import { DownloadBadge } from "@dewey/components/book/book-download"
import { MobileDetailHeader } from "@dewey/components/detail/detail-layout"
import { DetailSkeleton } from "@dewey/components/detail/detail-skeleton"
import { CoverPlaceholder } from "@dewey/components/generic/cover-placeholder"
import { CoverProgress } from "@dewey/components/generic/cover-progress"
import { EditButton } from "@dewey/components/generic/edit-button"
import { HtmlViewer } from "@dewey/components/html-editor"
import { AudibleIcon } from "@dewey/components/icons/audible"
import { QueryError } from "@dewey/components/status-page.tsx"
import { Button } from "@dewey/components/ui/button"
import { useCanPlay, useCoverSrc } from "@dewey/downloads"
import { useEntityPage } from "@dewey/hooks/use-entity-page"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { entityHref } from "@dewey/lib/entity-href"
import {
  Section,
  chapterSections,
  trackSections,
  locateSection,
  playback,
  useBookProgress,
  usePlayback,
  usePlayingChapter,
} from "@dewey/playback"
import { useCurrentUser } from "@dewey/queries/current-user-queries"
import { useBook, useBookFiles } from "@dewey/queries/resource-queries"
import { SectionList, SectionListSkeleton } from "../track/section-list"
import { toReadableTime, toRuntime } from "../track/track-time-format"

const RATING_MAX = 5

const Rating: FC<{ value: number }> = ({ value }) => {
  const stars = Array.from({ length: RATING_MAX }, (_, index) => index)
  const filled = (Math.min(Math.max(value, 0), RATING_MAX) / RATING_MAX) * 100

  return (
    <div className="flex items-center gap-2">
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
      <span className="text-sm tabular-nums">{value.toFixed(1)}</span>
    </div>
  )
}

const BookProgress: FC<{ book: Book; className?: string }> = ({ book, className }) => {
  const { inProgress, remainingMs } = useBookProgress(book)

  // Height is reserved even without progress so starting playback does not shift the layout.
  return (
    <div className={cn("text-muted-foreground min-h-[1lh] text-xs whitespace-nowrap", className)}>
      {inProgress ? `${toReadableTime(remainingMs / 1000)} left` : null}
    </div>
  )
}

const MetaRow: FC<{ icon: LucideIcon; children: ReactNode }> = ({ icon: Icon, children }) => (
  <div className="text-muted-foreground flex min-w-0 items-baseline gap-2 text-sm">
    <Icon aria-hidden className="size-4 shrink-0 translate-y-0.5" />
    <div className="min-w-0 grow">{children}</div>
  </div>
)

const MetaItem: FC<{ icon: LucideIcon; children: ReactNode }> = ({ icon: Icon, children }) => (
  <span className="text-muted-foreground flex items-center gap-1.5 text-sm whitespace-nowrap">
    <Icon aria-hidden className="size-4 shrink-0" />
    {children}
  </span>
)

interface CoverProps {
  book: Book
  className: string
}

// Isolated so live position updates only re-render the overlay, not the whole page.
const CoverIndicators: FC<{ book: Book }> = ({ book }) => {
  const { finished, inProgress, fraction } = useBookProgress(book)

  return (
    <>
      <DownloadBadge bookId={book.id} />
      {finished ? (
        <div
          aria-label="Played"
          className="absolute top-0 right-0 flex size-11 items-center justify-center rounded-bl-lg bg-black/55 text-white/90 backdrop-blur-sm"
        >
          <CheckIcon className="size-5" strokeWidth={2.5} />
        </div>
      ) : null}
      {inProgress ? <CoverProgress fraction={fraction} /> : null}
    </>
  )
}

const Cover: FC<CoverProps> = ({ book, className }) => {
  const cover = useCoverSrc()
  return (
    <div className={cn("relative overflow-hidden rounded-lg", className)}>
      {book.coverID ? (
        <img
          className="border-border w-full rounded-lg border object-cover shadow-lg shadow-black/25"
          alt={book.title}
          src={cover(book.coverID)}
        />
      ) : (
        <CoverPlaceholder className="aspect-square w-full rounded-lg shadow-[0_1px_5px_rgba(0,0,0,0.4)]" />
      )}
      <CoverIndicators book={book} />
    </div>
  )
}

interface MetaProps {
  book: Book
  libraryId: UUID
  runtime: number
}

const Meta: FC<MetaProps> = ({ book, libraryId, runtime }) => (
  <>
    {book.authors.length > 0 ? (
      <MetaRow icon={UserIcon}>
        <DetailList
          items={book.authors.map(author => ({
            key: author.id,
            label: author.name,
            href: entityHref("authors", libraryId, author.id, author.name),
          }))}
        />
      </MetaRow>
    ) : null}

    {book.series.length > 0 ? (
      <MetaRow icon={LayersIcon}>
        <DetailList
          items={book.series.map(series => ({
            key: series.id,
            label: series.index === null ? series.title : `${series.title} #${series.index}`,
            href: entityHref("series", libraryId, series.id, series.title),
          }))}
        />
      </MetaRow>
    ) : null}

    {book.narrators.length > 0 ? (
      <MetaRow icon={MicIcon}>
        <DetailList
          items={book.narrators.map(narrator => ({
            key: narrator,
            label: narrator,
            href: `/libraries/${libraryId}/narrators/${encodeURIComponent(narrator)}`,
          }))}
        />
      </MetaRow>
    ) : null}

    {book.genres.length > 0 ? (
      <MetaRow icon={TagsIcon}>
        <DetailList
          items={book.genres.map(genre => ({
            key: genre,
            label: genre,
            href: `/libraries/${libraryId}/genres/${encodeURIComponent(genre)}`,
          }))}
        />
      </MetaRow>
    ) : null}

    <div className="flex flex-wrap items-center gap-x-5 gap-y-1.5">
      {runtime ? <MetaItem icon={ClockIcon}>{toRuntime(runtime)}</MetaItem> : null}
      {book.releaseDate ? <MetaItem icon={CalendarIcon}>{parseDate(book.releaseDate).getFullYear()}</MetaItem> : null}
      {book.publisher ? <MetaItem icon={BuildingIcon}>{book.publisher}</MetaItem> : null}
      {book.language ? (
        <MetaItem icon={LanguagesIcon}>
          <span className="capitalize">{book.language}</span>
        </MetaItem>
      ) : null}
      {book.isbn ? (
        <MetaItem icon={BarcodeIcon}>
          <span className="tabular-nums">{book.isbn}</span>
        </MetaItem>
      ) : null}
      {book.asin ? (
        <MetaItem icon={AudibleIcon}>
          <span className="tabular-nums">{book.asin}</span>
        </MetaItem>
      ) : null}
    </div>
  </>
)

interface HeaderProps extends MetaProps {
  chaptersLabel: string | undefined
  actions: ReactNode
}

const DesktopHeader: FC<HeaderProps> = ({ book, libraryId, runtime, actions }) => (
  <div className="grid grid-cols-[auto_minmax(0,1fr)] items-start gap-x-8 gap-y-5">
    <div className="flex w-56 shrink-0 flex-col gap-2 self-center lg:w-64">
      <Cover book={book} className="w-full" />
      <BookProgress book={book} className="text-center" />
    </div>

    <div className="flex min-w-0 flex-col gap-2">
      <h1 className="min-w-0 text-4xl font-bold tracking-tight text-balance">{book.title}</h1>

      {book.providerRating ? <Rating value={book.providerRating} /> : null}

      <div className="border-border/60 mt-1 flex flex-col gap-1.5 border-t pt-3">
        <Meta book={book} libraryId={libraryId} runtime={runtime} />
      </div>

      <div className="flex items-center gap-3 pt-4">{actions}</div>
    </div>

    {book.description ? (
      <div className="col-span-2">
        <HtmlViewer content={book.description} collapsedLines={3} />
      </div>
    ) : null}
  </div>
)

const MobileHeader: FC<HeaderProps> = ({ book, libraryId, runtime, chaptersLabel, actions }) => {
  const cover = useCoverSrc()

  return (
    <MobileDetailHeader
      title={book.title}
      backdrop={cover(book.coverID)}
      art={<Cover book={book} className="w-full" />}
      actions={actions}
      revealTop={
        book.publisher ? <div className="text-muted-foreground pb-1.5 text-center text-sm">{book.publisher}</div> : null
      }
      stats={
        <>
          {book.providerRating ? <Rating value={book.providerRating} /> : null}
          {runtime ? <span>{toRuntime(runtime)}</span> : null}
          {chaptersLabel ? <span>{chaptersLabel}</span> : null}
          <BookProgress book={book} />
        </>
      }
      revealBottom={
        <div className="flex flex-col gap-4 pt-4 text-left">
          {book.description ? <HtmlViewer content={book.description} collapsedLines={3} /> : null}

          <div className="border-border/60 flex flex-col gap-2 rounded-lg border p-4">
            <Meta book={book} libraryId={libraryId} runtime={0} />
          </div>
        </div>
      }
    />
  )
}

const BookPageActions: FC<{ book: Book; isDesktop: boolean }> = ({ book, isDesktop }) => {
  const { play, finished } = useBookActions(book)
  const openEdit = useOpenBookEdit(book)

  return (
    <>
      <Button onPress={play.run} isDisabled={play.isDisabled} className="h-11 grow px-5 md:h-10 md:grow-0">
        <CirclePlayIcon className="mr-2" />
        {/* Sized to the longest label, so switching between Play and Resume does not shift the buttons next to it. */}
        <span className="grid justify-items-center">
          <span aria-hidden className="invisible col-start-1 row-start-1">
            Resume
          </span>
          <span className="col-start-1 row-start-1">{play.label}</span>
        </span>
      </Button>
      <Button
        variant="ghost"
        size="icon-lg"
        aria-label={finished.label}
        aria-pressed={finished.isFinished}
        isDisabled={finished.isDisabled}
        onPress={finished.run}
        className={cn(
          "aspect-square h-11 w-auto! shrink-0 grow-0! px-0! sm:h-10",
          finished.isFinished ? "text-primary" : "text-muted-foreground hover:text-foreground",
          finished.offlineClass
        )}
      >
        {finished.isFinished ? (
          <CircleCheckIcon className="[&>path]:stroke-background size-5 fill-current" />
        ) : (
          <CircleCheckIcon className="size-5" />
        )}
      </Button>
      {isDesktop ? (
        <EditButton
          onPress={openEdit}
          iconOnly
          variant="ghost"
          className="text-muted-foreground hover:text-foreground aspect-square h-10 w-auto px-0"
        />
      ) : null}
      <BookActionsMenu book={book} withEdit={!isDesktop} />
    </>
  )
}

type SectionView = "chapters" | "tracks" | "files"

interface ViewOption {
  value: SectionView
  label: string
  sections: Section[]
  playing: number
}

const BookSections: FC<{ book: BookDetailed; runtime: number }> = ({ book, runtime }) => {
  const [view, setView] = useState<SectionView>(book.chapters.length > 0 ? "chapters" : "tracks")
  const isAdmin = useCurrentUser().data?.permissions.isAdmin ?? false
  const { data: files } = useBookFiles(book.libraryId, book.id, isAdmin)
  const isCurrentBook = usePlayback(s => s.book?.id === book.id)
  const playingChapter = usePlayingChapter()
  const playingTrack = usePlayback(s => s.trackIndex)
  const isPlaying = usePlayback(s => !s.paused)
  const canPlay = useCanPlay(book.id)

  const paths = new Map(files?.map(file => [file.trackId, file.path]))
  const views: ViewOption[] = [
    {
      value: "chapters",
      label: pluralize(book.chapters.length, "Chapter"),
      sections: chapterSections(book.chapters),
      playing: playingChapter,
    },
    {
      value: "tracks",
      label: pluralize(book.tracks.length, "Track"),
      sections: trackSections(book.tracks),
      playing: playingTrack,
    },
  ]
  if (isAdmin)
    views.push({
      value: "files",
      label: pluralize(book.tracks.length, "File"),
      sections: trackSections(book.tracks, track => paths.get(track.id) ?? track.title),
      playing: playingTrack,
    })
  const { sections, playing } = views.find(option => option.value === view) ?? views[1]
  const playedCount = isCurrentBook
    ? playing
    : book.status === "FINISHED"
      ? sections.length
      : locateSection(sections, book.positionMs)

  return (
    <SectionList
      className="pt-8 md:pt-10"
      label={
        <RadioGroup
          aria-label="Show"
          orientation="horizontal"
          value={view}
          onChange={value => setView(value as SectionView)}
          className="flex gap-4"
        >
          {views.map(({ value, label }) => (
            <Radio
              key={value}
              value={value}
              className="data-selected:text-foreground data-focus-visible:ring-ring/50 cursor-pointer rounded-sm outline-none data-focus-visible:ring-3"
            >
              {label}
            </Radio>
          ))}
        </RadioGroup>
      }
      trailing={runtime ? toRuntime(runtime) : undefined}
      sections={sections}
      activeIndex={isCurrentBook ? playing : undefined}
      playedCount={playedCount}
      playing={isPlaying}
      disabled={!canPlay}
      scrollTitles={view === "files"}
      onStart={index => void playback.play(book, { at: sections[index].startMs })}
      onToggle={playback.setPlaying}
    />
  )
}

export const BookDetails: FC<{ bookId: UUID; libraryId: UUID }> = ({ bookId, libraryId }) => {
  const isDesktop = useBreakpoint("md")
  const { data: book, error, refetch, isLoadingError, isPending } = useBook(libraryId, bookId)
  useEntityPage("books", libraryId, bookId, book?.title)

  if (isLoadingError) return <QueryError error={error} onRetry={refetch} />
  if (isPending)
    return (
      <DetailSkeleton>
        <SectionListSkeleton />
      </DetailSkeleton>
    )

  const totalDuration = book.tracks.reduce((sum, track) => sum + track.durationMs / 1000, 0)
  const chaptersLabel = book.chapters.length > 0 ? pluralize(book.chapters.length, "Chapter") : undefined

  const actions = <BookPageActions book={book} isDesktop={isDesktop} />

  const Header = isDesktop ? DesktopHeader : MobileHeader

  return (
    <div className="mx-auto w-full max-w-5xl min-w-0">
      <Header
        book={book}
        libraryId={libraryId}
        runtime={totalDuration}
        chaptersLabel={chaptersLabel}
        actions={actions}
      />

      {book.tracks.length > 0 ? <BookSections key={book.id} book={book} runtime={totalDuration} /> : null}
    </div>
  )
}
export default BookDetails
