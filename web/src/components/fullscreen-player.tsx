import { cn } from "cn"
import { ChevronDownIcon } from "lucide-react"
import { frame, motion, useMotionValue } from "motion/react"
import { FC, Fragment, memo, startTransition, useCallback, useEffect, useMemo, useRef, useState } from "react"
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
import { glide, useGlideStyle } from "@dewey/lib/glide"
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

// Longer than the dock takes to slide in.
const PREPARE_DELAY = 700
const CLOSE_FRACTION = 0.22
const CLOSE_VELOCITY = 600
const PANE_DISTANCE = 60
const PANE_VELOCITY = 400

const slideSheet = (y: number) => ({ transform: `translateY(${y}px)` })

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

export const FullscreenPlayer: FC<{ player: FullscreenPlayerController }> = memo(({ player }) => {
  const { visible, close } = player
  const book = usePlayback(s => s.book)

  useEffect(() => {
    if (visible && !book) close()
  }, [visible, book, close])

  // Mounting and laying out the player takes longer than a frame, so it is done ahead of time and waits below the screen.
  const playing = !!book
  const [prepared, setPrepared] = useState(false)
  useEffect(() => {
    if (!playing) return
    const timer = setTimeout(() => startTransition(() => setPrepared(true)), PREPARE_DELAY)
    return () => {
      clearTimeout(timer)
      setPrepared(false)
    }
  }, [playing])

  if (!book || !(visible || prepared)) return null

  return createPortal(<FullscreenPlayerBody player={player} book={book} />, document.body)
})

const FullscreenPlayerBody: FC<{ player: FullscreenPlayerController; book: PlayingBook }> = ({ player, book }) => {
  const { y, viewportWidth, viewportHeight, visible, expanded, close } = player
  const isDesktop = useBreakpoint("md")
  const chapters = useMemo(() => chapterSections(book.chapters), [book.chapters])
  const index = usePlayingChapter()
  const chapter = chapters[index]
  const hasNext = useHasNextChapter()
  const { progress, elapsed, duration, scrub, scrubEnd } = useSeekBar(visible)
  const playing = usePlayback(s => !s.paused)
  const loading = usePlayback(s => s.loading)
  const canGoPrevious = useCanGoPrevious()
  const [pane, setPane] = useState(0)
  const [queueAtTop, setQueueAtTop] = useState(true)
  const queue = useRef<HTMLDivElement>(null)
  const x = useMotionValue(0)
  const sheet = useGlideStyle(y, slideSheet)
  const panes = useGlideStyle(
    x,
    useCallback((x: number) => ({ transform: `translateX(${isDesktop ? 0 : x}px)` }), [isDesktop])
  )

  if (!visible && pane !== 0) setPane(0)
  useEffect(() => {
    if (visible) return
    x.jump(0)
    queue.current?.scrollTo(0, 0)
  }, [visible, x])

  const goToPane = (next: number) => {
    setPane(next)
    void glide(x, -next * viewportWidth, playerSpring)
  }

  useEvent(window, "resize", () => x.jump(-pane * window.innerWidth))

  // motion stops both values as soon as a finger lands, but only calls onDragEnd if it then moves.
  const pressed = useRef(false)
  const onDragStart = () => void (pressed.current = false)
  const settle = useRef<() => void>(undefined)
  useEffect(() => {
    settle.current = () => {
      player.settle()
      goToPane(pane)
    }
  })
  // After motion's own handlers. For a tap they start an animation that stays where it is, and a very fast drag only
  // starts when the finger is already gone. The ref, because the tap can change the pane before that.
  const onPointerEnd = (event: PointerEvent) => {
    // motion only follows the first finger, so another one must not settle what that one still drags.
    if (!event.isPrimary) return
    frame.postRender(() => {
      if (!pressed.current) return
      pressed.current = false
      settle.current?.()
    })
  }
  useEvent(window, "pointerup", onPointerEnd)
  useEvent(window, "pointercancel", onPointerEnd)
  useEvent(window, "keydown", event => {
    if (visible && event.key === "Escape") close()
  })

  const coverSrc = useCoverSrc()
  const cover = coverSrc(book.coverID)

  return (
    <div
      ref={sheet}
      onPointerDownCapture={event => {
        if (event.isPrimary) pressed.current = true
      }}
      style={{ height: viewportHeight }}
      className="bg-card fixed inset-x-0 top-0 z-30 overflow-hidden will-change-transform"
    >
      <motion.div
        // Closed it is only out of sight. Hidden by CSS, it would be drawn for the first time in the middle of opening.
        // Not on the element around it, because React Aria clears inert on the children of body when a combobox closes.
        inert={!visible}
        drag={isDesktop ? false : "y"}
        _dragY={y}
        dragDirectionLock
        dragConstraints={{ top: 0, bottom: viewportHeight }}
        dragElastic={0}
        dragMomentum={false}
        onDragStart={onDragStart}
        onDragEnd={(_event, info) => {
          const vertical = Math.abs(info.offset.y) >= Math.abs(info.offset.x)
          const far = y.get() > viewportHeight * CLOSE_FRACTION || info.velocity.y > CLOSE_VELOCITY
          if (expanded && vertical && far) close()
          else player.settle()
        }}
        className="flex h-full touch-none flex-col"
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

          <div className="flex min-h-0 grow overflow-hidden">
            <div ref={panes} className="flex w-[200%] shrink-0 will-change-transform md:w-full">
              <motion.div
                className="flex w-full"
                drag={isDesktop ? false : "x"}
                _dragX={x}
                dragDirectionLock
                dragConstraints={{ left: -viewportWidth, right: 0 }}
                dragElastic={0.12}
                dragMomentum={false}
                onDragStart={onDragStart}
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
                      className="w-full [--bar-h:6px]"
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
                    ref={queue}
                    onScroll={event => setQueueAtTop(event.currentTarget.scrollTop <= 0)}
                    className={cn(
                      "min-h-0 grow overflow-y-auto overscroll-contain",
                      queueAtTop ? "touch-pan-down" : "touch-pan-y"
                    )}
                  >
                    <SectionList
                      className="md:px-12 md:pb-6 [&_li>button]:py-2.5"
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
        </div>
      </motion.div>
    </div>
  )
}
