import { cn } from "cn"
import { ChevronDownIcon } from "lucide-react"
import { animate, motion, useMotionValue } from "motion/react"
import { FC, Fragment, useDeferredValue, useEffect, useMemo, useRef, useState } from "react"
import { createPortal } from "react-dom"
import { BlurredCover } from "@dewey/components/blurred-cover"
import { CoverPlaceholder } from "@dewey/components/generic/cover-placeholder"
import { Link } from "@dewey/components/link.tsx"
import { PlayerButton } from "@dewey/components/player-button"
import {
  LoadingRing,
  PlayPauseIcon,
  RotateCcwIcon,
  RotateCwIcon,
  SkipBackIcon,
  SkipForwardIcon,
} from "@dewey/components/player-icons"
import { PlaybackSpeedPicker, SleepTimerPicker } from "@dewey/components/player-pickers"
import { ProgressBar } from "@dewey/components/progress-bar"
import { Button } from "@dewey/components/ui/button"
import { useCoverSrc } from "@dewey/downloads"
import { useEvent } from "@dewey/hooks/use-event"
import { FullscreenPlayerController, playerSpring } from "@dewey/hooks/use-fullscreen-player"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { entityHref } from "@dewey/lib/entity-href"
import {
  PlayingBook,
  SKIP_BACK,
  Section,
  SKIP_FORWARD,
  chapterSections,
  playback,
  useCanGoPrevious,
  useHasNextChapter,
  usePlayback,
  usePlayingChapter,
  useSeekBar,
} from "@dewey/playback"
import { PlaybackTime } from "./playback-time"
import { SectionList } from "./track/section-list"

const CLOSE_FRACTION = 0.22
const CLOSE_VELOCITY = 600
const PANE_DISTANCE = 60
const PANE_VELOCITY = 400

const NO_SECTIONS: Section[] = []

const bylineLink = "hover:underline focus-visible:underline focus-visible:outline-none"

export const BookByline: FC<{ book: PlayingBook }> = ({ book }) => (
  <>
    {book.authors.map((author, position) => (
      <Fragment key={author.id}>
        {position > 0 ? ", " : null}
        <Link href={entityHref("authors", book.libraryId, author.id, author.name)} className={bylineLink}>
          {author.name}
        </Link>
      </Fragment>
    ))}
    {book.authors.length ? " - " : null}
    <Link href={entityHref("books", book.libraryId, book.id, book.title)} className={bylineLink}>
      {book.title}
    </Link>
  </>
)

export const FullscreenPlayer: FC<{ player: FullscreenPlayerController }> = ({ player }) => {
  const { visible, close } = player
  const book = usePlayback(s => s.book)

  useEffect(() => {
    if (visible && !book) close()
  }, [visible, book, close])

  if (!visible || !book) return null

  return <FullscreenPlayerBody player={player} book={book} />
}

const FullscreenPlayerBody: FC<{ player: FullscreenPlayerController; book: PlayingBook }> = ({ player, book }) => {
  const { y, viewportHeight, close } = player
  const isDesktop = useBreakpoint("md")
  const chapters = useMemo(() => chapterSections(book.chapters), [book.chapters])
  // Mounting every chapter row in the frame the player opens stalls its slide-in on slow phones, so the rows follow in
  // an interruptible background render that yields to the animation.
  const listedChapters = useDeferredValue(chapters, NO_SECTIONS)
  const index = usePlayingChapter()
  const chapter = chapters[index]
  const hasNext = useHasNextChapter()
  const { progress, elapsed, duration, scrub, scrubEnd } = useSeekBar()
  const playing = usePlayback(s => !s.paused)
  const loading = usePlayback(s => s.loading)
  const canGoPrevious = useCanGoPrevious()
  const [pane, setPane] = useState(0)
  const [queueAtTop, setQueueAtTop] = useState(true)
  const viewport = useRef<HTMLDivElement>(null)
  const x = useMotionValue(0)

  const paneWidth = () => viewport.current?.clientWidth ?? 0

  const goToPane = (next: number) => {
    setPane(next)
    animate(x, -next * paneWidth(), playerSpring)
  }

  useEvent(window, "resize", () => x.set(-pane * paneWidth()))
  useEvent(window, "keydown", event => {
    if (event.key === "Escape") close()
  })

  const coverSrc = useCoverSrc()
  const cover = coverSrc(book.coverID)

  return createPortal(
    <motion.div
      style={{ y, height: viewportHeight }}
      drag={isDesktop ? false : "y"}
      dragDirectionLock
      dragConstraints={{ top: 0, bottom: viewportHeight }}
      dragElastic={0}
      dragMomentum={false}
      onDragEnd={(_event, info) => {
        if (Math.abs(info.offset.y) < Math.abs(info.offset.x)) return
        if (y.get() > viewportHeight * CLOSE_FRACTION || info.velocity.y > CLOSE_VELOCITY) return close()
        animate(y, 0, playerSpring)
      }}
      className="bg-card fixed inset-x-0 top-0 z-30 flex touch-none flex-col overflow-hidden"
    >
      {cover ? (
        <div aria-hidden className="pointer-events-none absolute inset-0">
          <BlurredCover src={cover} className="h-full w-full scale-125 object-cover opacity-40" />
          <div className="from-background/40 to-background/75 absolute inset-0 bg-gradient-to-b" />
        </div>
      ) : null}

      <div className="relative flex min-h-0 grow flex-col pt-[calc(env(safe-area-inset-top)+0.75rem)] pb-[calc(env(safe-area-inset-bottom)+1.5rem)] md:pb-0">
        <div className="hidden justify-end px-3 md:flex">
          <PlayerButton label="Close player" onPress={close} className="size-10 rounded-full">
            <ChevronDownIcon className="size-6" />
          </PlayerButton>
        </div>
        <div className="flex items-center justify-center gap-2 pt-3 md:hidden">
          {["Now playing", "Queue"].map((label, index) => (
            <button
              key={label}
              type="button"
              aria-label={label}
              aria-current={pane === index ? "true" : undefined}
              onClick={() => goToPane(index)}
              className={cn(
                "h-1.5 rounded-full transition-all",
                pane === index ? "bg-foreground w-5" : "bg-muted-foreground/40 w-1.5"
              )}
            />
          ))}
        </div>

        <div ref={viewport} className="flex min-h-0 grow overflow-hidden">
          <motion.div
            style={{ x: isDesktop ? 0 : x }}
            className="flex w-[200%] shrink-0 md:w-full"
            drag={isDesktop ? false : "x"}
            dragDirectionLock
            dragConstraints={viewport}
            dragElastic={0.12}
            dragMomentum={false}
            onDragEnd={(_event, info) => {
              if (Math.abs(info.offset.x) < Math.abs(info.offset.y)) return goToPane(pane)
              if (info.offset.x < -PANE_DISTANCE || info.velocity.x < -PANE_VELOCITY) return goToPane(1)
              if (info.offset.x > PANE_DISTANCE || info.velocity.x > PANE_VELOCITY) return goToPane(0)
              goToPane(pane)
            }}
          >
            <div className="flex w-1/2 min-w-0 flex-col px-6 md:px-12 md:pb-6">
              <div className="flex min-h-0 grow items-center justify-center py-6">
                {cover ? (
                  <img
                    alt={book.title}
                    src={cover}
                    className="max-h-full w-full max-w-sm rounded-2xl object-contain shadow-2xl shadow-black/40 md:aspect-square md:max-h-none md:w-[min(28rem,100%,100dvh-28rem)] md:max-w-none md:object-cover 2xl:w-[min(32rem,100%,100dvh-28rem)]"
                  />
                ) : (
                  <CoverPlaceholder className="aspect-square w-full max-w-sm rounded-2xl shadow-2xl shadow-black/40 md:w-[min(28rem,100%,100dvh-28rem)] md:max-w-none 2xl:w-[min(32rem,100%,100dvh-28rem)]" />
                )}
              </div>

              <div className="flex min-w-0 flex-col gap-1 md:text-center">
                <Link
                  href={entityHref("books", book.libraryId, book.id, book.title)}
                  className="block truncate text-xl font-bold tracking-tight outline-none 2xl:text-3xl"
                >
                  {chapter ? chapter.title : book.title}
                </Link>
                <div className="text-muted-foreground truncate text-sm 2xl:text-base">
                  <BookByline book={book} />
                </div>
              </div>

              <div className="pt-6">
                <ProgressBar
                  label="Seek"
                  className="w-full"
                  trackClassName="rounded-full"
                  progress={progress}
                  onScrub={scrub}
                  onScrubEnd={scrubEnd}
                />
                <div className="text-muted-foreground flex items-center justify-between text-xs tabular-nums">
                  <span>
                    <PlaybackTime seconds={elapsed} />
                  </span>
                  <span>
                    <PlaybackTime seconds={duration} />
                  </span>
                </div>
              </div>

              <div className="flex items-center justify-between pt-4">
                <PlayerButton
                  label="Previous chapter"
                  onPress={playback.previous}
                  isDisabled={!canGoPrevious}
                  className="size-11 rounded-full"
                >
                  <SkipBackIcon className="size-6" />
                </PlayerButton>
                <PlayerButton
                  label={`Skip back ${SKIP_BACK} seconds`}
                  onPress={() => playback.skip(-SKIP_BACK)}
                  className="size-12 rounded-full"
                >
                  <RotateCcwIcon className="size-7" seconds={SKIP_BACK} />
                </PlayerButton>
                <Button
                  aria-label={playing ? "Pause" : "Play"}
                  onPress={playback.toggle}
                  className="relative size-16 rounded-full [&_svg]:stroke-[1.5]"
                >
                  <PlayPauseIcon playing={playing} className="size-8" />
                  <LoadingRing loading={loading} className="text-primary -inset-2" />
                </Button>
                <PlayerButton
                  label={`Skip forward ${SKIP_FORWARD} seconds`}
                  onPress={() => playback.skip(SKIP_FORWARD)}
                  className="size-12 rounded-full"
                >
                  <RotateCwIcon className="size-7" seconds={SKIP_FORWARD} />
                </PlayerButton>
                <PlayerButton
                  label="Next chapter"
                  onPress={playback.next}
                  isDisabled={!hasNext}
                  className="size-11 rounded-full"
                >
                  <SkipForwardIcon className="size-6" />
                </PlayerButton>
              </div>

              <div className="flex items-center justify-between pt-4">
                <PlaybackSpeedPicker />
                <SleepTimerPicker />
              </div>
            </div>

            <div className="flex w-1/2 min-w-0 flex-col px-4 pt-4 md:px-0 md:pt-0">
              <div
                onScroll={event => setQueueAtTop(event.currentTarget.scrollTop <= 0)}
                className={cn(
                  "min-h-0 grow overflow-y-auto overscroll-contain",
                  queueAtTop ? "touch-pan-down" : "touch-pan-y"
                )}
              >
                <SectionList
                  className="md:px-12 md:pb-6 [&_li>button]:py-2.5"
                  sections={listedChapters}
                  activeIndex={index}
                  playedCount={index}
                  playing={playing}
                  onStart={playback.jumpTo}
                  onToggle={playback.setPlaying}
                />
              </div>
            </div>
          </motion.div>
        </div>
      </div>
    </motion.div>,
    document.body
  )
}
