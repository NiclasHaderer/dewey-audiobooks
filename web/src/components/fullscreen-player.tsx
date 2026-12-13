import { cn } from "cn"
import { ImageOffIcon } from "lucide-react"
import { animate, motion, useMotionValue } from "motion/react"
import { FC, Fragment, useEffect, useRef, useState } from "react"
import { createPortal } from "react-dom"
import { Link } from "@dewey/components/link.tsx"
import { PlayerButton } from "@dewey/components/player-button"
import {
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
import { entityHref } from "@dewey/lib/entity-href"
import {
  PlayingBook,
  SKIP_BACK,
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

export const FullscreenPlayer: FC<{ player: FullscreenPlayerController; enabled: boolean }> = ({ player, enabled }) => {
  const { visible, close } = player
  const book = usePlayback(s => s.book)

  useEffect(() => {
    if (visible && (!book || !enabled)) close()
  }, [visible, book, enabled, close])

  if (!visible || !enabled || !book) return null

  return <FullscreenPlayerBody player={player} book={book} />
}

const FullscreenPlayerBody: FC<{ player: FullscreenPlayerController; book: PlayingBook }> = ({ player, book }) => {
  const { y, viewportHeight, close } = player
  const chapters = chapterSections(book.chapters)
  const index = usePlayingChapter()
  const chapter = chapters[index]
  const hasNext = useHasNextChapter()
  const { progress, elapsed, duration, scrub, scrubEnd } = useSeekBar()
  const playing = usePlayback(s => !s.paused)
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

  const coverSrc = useCoverSrc()
  const cover = coverSrc(book.coverID)

  return createPortal(
    <motion.div
      style={{ y, height: viewportHeight }}
      drag="y"
      dragDirectionLock
      dragConstraints={{ top: 0, bottom: viewportHeight }}
      dragElastic={0}
      dragMomentum={false}
      onDragEnd={(_event, info) => {
        if (Math.abs(info.offset.y) < Math.abs(info.offset.x)) return
        if (y.get() > viewportHeight * CLOSE_FRACTION || info.velocity.y > CLOSE_VELOCITY) return close()
        animate(y, 0, playerSpring)
      }}
      className="bg-card/75 fixed inset-x-0 top-0 z-30 flex touch-none flex-col overflow-hidden backdrop-blur-xl"
    >
      {cover ? (
        <div aria-hidden className="pointer-events-none absolute inset-0">
          <img src={cover} alt="" className="h-full w-full scale-125 object-cover opacity-40 blur-3xl" />
          <div className="from-background/40 to-background/75 absolute inset-0 bg-gradient-to-b" />
        </div>
      ) : null}

      <div className="relative flex min-h-0 grow flex-col pt-[calc(env(safe-area-inset-top)+0.75rem)] pb-[calc(env(safe-area-inset-bottom)+1.5rem)]">
        <div className="flex items-center justify-center gap-2 pt-3">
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
            style={{ x }}
            className="flex w-[200%] shrink-0"
            drag="x"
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
            <div className="flex w-1/2 min-w-0 flex-col px-6">
              <div className="flex min-h-0 grow items-center justify-center py-6">
                {cover ? (
                  <img
                    alt={book.title}
                    src={cover}
                    className="max-h-full w-full max-w-sm rounded-2xl object-contain shadow-2xl shadow-black/40"
                  />
                ) : (
                  <ImageOffIcon className="text-muted-foreground/60 size-32" />
                )}
              </div>

              <div className="flex min-w-0 flex-col gap-1">
                <Link
                  href={entityHref("books", book.libraryId, book.id, book.title)}
                  className="block truncate text-xl font-bold tracking-tight outline-none"
                >
                  {chapter ? `${chapter.number}. ${chapter.title}` : book.title}
                </Link>
                <div className="text-muted-foreground truncate text-sm">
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
                  className="size-16 rounded-full [&_svg]:stroke-[1.5]"
                >
                  <PlayPauseIcon playing={playing} className="size-8" />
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

            <div className="flex w-1/2 min-w-0 flex-col px-4 pt-4">
              <div
                onScroll={event => setQueueAtTop(event.currentTarget.scrollTop <= 0)}
                className={cn(
                  "min-h-0 grow overflow-y-auto overscroll-contain",
                  queueAtTop ? "touch-pan-down" : "touch-pan-y"
                )}
              >
                <SectionList
                  sections={chapters}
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
