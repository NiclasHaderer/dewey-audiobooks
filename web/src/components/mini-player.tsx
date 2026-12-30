import { cn } from "cn"
import { ChevronUpIcon, Volume1Icon, Volume2Icon, VolumeXIcon } from "lucide-react"
import { AnimatePresence, motion, useMotionValue, useMotionValueEvent } from "motion/react"
import { FC, PropsWithChildren, useRef, useState } from "react"
import { BookByline, FullscreenPlayer } from "@dewey/components/fullscreen-player"
import { CoverPlaceholder } from "@dewey/components/generic/cover-placeholder"
import { PlayerButton } from "@dewey/components/player-button"
import {
  LoadingRing,
  PlayPauseIcon,
  RotateCcwIcon,
  RotateCwIcon,
  SkipBackIcon,
  SkipForwardIcon,
  SquareIcon,
} from "@dewey/components/player-icons"
import { ProgressBar } from "@dewey/components/progress-bar"
import { Slider } from "@dewey/components/ui/slider"
import { useCoverSrc } from "@dewey/downloads"
import { FullscreenPlayerController } from "@dewey/hooks/use-fullscreen-player"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { glide, useGlideStyle } from "@dewey/lib/glide"
import {
  PlayingBook,
  SKIP_BACK,
  SKIP_FORWARD,
  Section,
  chapterSections,
  playback,
  useCanGoPrevious,
  useHasNextChapter,
  usePlayback,
  usePlayingChapter,
  useSeekBar,
  useVolume,
} from "@dewey/playback"
import { PlaybackTime } from "./playback-time"

const dockSpring = { type: "spring", stiffness: 520, damping: 32, mass: 0.7 } as const
const dockCollapse = { type: "spring", stiffness: 520, damping: 46, mass: 0.7 } as const
const DISMISS_DISTANCE = 96
const DISMISS_VELOCITY = 800
const DRAG_THRESHOLD = 16

const slideDown = (y: number) => ({ transform: `translateY(${y}px)` })

const SwipeDock: FC<
  PropsWithChildren<{ enabled: boolean; onDismiss: () => void; player: FullscreenPlayerController; className: string }>
> = ({ enabled, onDismiss, player, className, children }) => {
  const y = useMotionValue(0)
  const dragSink = useMotionValue(0)
  const dragged = useRef(false)
  const liftsPlayer = useRef(false)
  const origin = useRef(0)
  const dock = useGlideStyle(y, slideDown)

  return (
    <div ref={dock} className="will-change-transform">
      <motion.div
        _dragY={dragSink}
        drag={enabled ? "y" : false}
        dragDirectionLock
        dragConstraints={{ top: 0, bottom: 0 }}
        dragElastic={0}
        dragMomentum={false}
        onPointerDown={() => {
          dragged.current = false
        }}
        onDragStart={() => {
          dragged.current = true
          liftsPlayer.current = false
          y.stop()
          // Caught on its way back, the dock follows from where it is. At rest it only moves past the threshold.
          origin.current = y.get() || -DRAG_THRESHOLD
        }}
        onClick={event => {
          if (!enabled || dragged.current) return
          if ((event.target as HTMLElement).closest("[data-dock-control]")) return
          player.open()
        }}
        onDrag={(_event, info) => {
          y.set(Math.max(0, origin.current + info.offset.y))
          if (info.offset.y < 0) liftsPlayer.current = true
          if (liftsPlayer.current) player.drag(Math.min(0, info.offset.y + DRAG_THRESHOLD))
        }}
        onDragEnd={(_event, info) => {
          if (info.offset.y > DISMISS_DISTANCE || info.velocity.y > DISMISS_VELOCITY) {
            if (liftsPlayer.current) player.settle()
            return onDismiss()
          }
          void glide(y, 0, dockSpring)
          if (liftsPlayer.current) player.release(Math.min(0, info.offset.y + DRAG_THRESHOLD), info.velocity.y)
        }}
        className={cn(className, enabled && "touch-none!")}
      >
        {children}
      </motion.div>
    </div>
  )
}

const Cover: FC<{ book: PlayingBook }> = ({ book }) => {
  const cover = useCoverSrc()
  return book.coverID ? (
    <img className="size-12 rounded-md object-cover md:size-16" alt={book.title} src={cover(book.coverID)} />
  ) : (
    <CoverPlaceholder className="size-12 rounded-md md:size-16" iconClassName="size-5" />
  )
}

const VolumeIcon: FC<{ level: number; className?: string }> = ({ level, className }) => {
  const Icon = level === 0 ? VolumeXIcon : level < 0.5 ? Volume1Icon : Volume2Icon
  return <Icon className={className} />
}

const VolumeControl: FC<{ volume: ReturnType<typeof useVolume> }> = ({ volume }) => (
  <div className="group/volume flex shrink-0 items-center">
    <PlayerButton
      label={volume.level > 0 ? "Mute" : "Unmute"}
      onPress={volume.toggleMute}
      className="size-10 rounded-full"
    >
      <VolumeIcon level={volume.level} className="size-5" />
    </PlayerButton>
    <div className="w-0 overflow-hidden opacity-0 transition-[width,opacity] duration-150 group-focus-within/volume:w-24 group-focus-within/volume:opacity-100 group-hover/volume:w-24 group-hover/volume:opacity-100">
      <div className="w-24 px-3">
        <Slider
          aria-label="Volume"
          className="h-10 [&_[data-slot=slider-range]]:rounded-r-full"
          minValue={0}
          maxValue={1}
          step={0.01}
          formatOptions={{ style: "percent" }}
          value={volume.level}
          onChange={volume.set}
        />
      </div>
    </div>
  </div>
)

const ChapterLabel: FC<{ book: PlayingBook; chapter: Section | undefined; linked?: boolean }> = ({
  book,
  chapter,
  linked,
}) => (
  <div className="min-w-0 grow">
    <div className="truncate text-sm font-medium">{chapter ? `${chapter.number}. ${chapter.title}` : book.title}</div>
    <div className="text-muted-foreground truncate text-xs">
      {linked ? (
        <BookByline book={book} />
      ) : (
        <>
          {book.authors.map(author => author.name).join(", ")}
          {book.authors.length ? " - " : null}
          {book.title}
        </>
      )}
    </div>
  </div>
)

export const MiniPlayer: FC<{ player: FullscreenPlayerController }> = ({ player }) => {
  const [covered, setCovered] = useState(player.expanded)
  useMotionValueEvent(player.y, "change", y => setCovered(y === 0))
  useMotionValueEvent(player.y, "animationStart", () => setCovered(false))
  // A tap on the open player starts an animation too, and ends it without a change. Not get(), because that asks the
  // animation for the value, and a glide has already dropped its own by now.
  const onAnimationEnd = () => setCovered(player.y.getCurrent() === 0)
  useMotionValueEvent(player.y, "animationComplete", onAnimationEnd)
  useMotionValueEvent(player.y, "animationCancel", onAnimationEnd)
  const book = usePlayback(s => s.book)
  const playingChapter = usePlayingChapter()
  const chapter = book ? chapterSections(book.chapters)[playingChapter] : undefined
  const hasNext = useHasNextChapter()
  const { progress, elapsed, duration, scrub, scrubEnd } = useSeekBar(!covered)
  // Holds the level that unmuting returns to, so it has to outlive the dock.
  const volume = useVolume()
  const playing = usePlayback(s => !s.paused)
  const loading = usePlayback(s => s.loading)
  const canGoPrevious = useCanGoPrevious()
  const isDesktop = useBreakpoint("md")

  return (
    <>
      <FullscreenPlayer player={player} />
      {/* The dock's height feeds --bottom-height, so animating it would restyle and lay out the whole page on every
          frame. */}
      <div className="overflow-clip [overflow-clip-margin:12px]">
        <AnimatePresence initial={false}>
          {book ? (
            <motion.div
              key="playback"
              initial={{ y: "100%" }}
              animate={{ y: 0 }}
              exit={{ y: "100%", transition: dockCollapse }}
              transition={dockSpring}
            >
              <div className="px-2 pb-2 md:px-3 md:pb-3">
                <SwipeDock
                  enabled={!isDesktop}
                  onDismiss={() => playback.stop()}
                  player={player}
                  className="bg-card/60 touch:bg-card md:bg-card no-touch:max-md:backdrop-blur-xl relative flex h-20 items-center gap-3 rounded-xl px-3 md:h-24"
                >
                  <div data-dock-control className="absolute -top-[3px] right-0 left-0 z-10 max-md:pointer-events-none">
                    <ProgressBar
                      label="Seek"
                      className="w-full max-md:[--bar-h:2px]"
                      trackClassName="h-3.5 rounded-t-xl"
                      progress={progress}
                      onScrub={scrub}
                      onScrubEnd={scrubEnd}
                    />
                  </div>

                  {isDesktop ? (
                    <div className="mr-auto flex min-w-0 items-center gap-3">
                      <button
                        type="button"
                        aria-label="Open player"
                        onClick={player.open}
                        className="group/cover focus-visible:ring-ring/50 relative shrink-0 cursor-pointer rounded-md outline-none focus-visible:ring-3"
                      >
                        <Cover book={book} />
                        <span className="touch:opacity-100 absolute inset-0 flex items-center justify-center rounded-md bg-black/45 text-white/90 opacity-0 transition-opacity duration-150 group-hover/cover:opacity-100 group-focus-visible/cover:opacity-100">
                          <ChevronUpIcon className="size-6" />
                        </span>
                      </button>
                      <ChapterLabel book={book} chapter={chapter} linked />
                    </div>
                  ) : (
                    <button
                      type="button"
                      aria-label="Open player"
                      className="flex min-w-0 grow items-center gap-3 text-left outline-none"
                    >
                      <Cover book={book} />
                      <ChapterLabel book={book} chapter={chapter} />
                    </button>
                  )}

                  {isDesktop ? (
                    <>
                      <div className="text-muted-foreground flex shrink-0 items-center text-sm tabular-nums">
                        <PlaybackTime seconds={elapsed} /> / <PlaybackTime seconds={duration} />
                      </div>
                      <VolumeControl volume={volume} />
                    </>
                  ) : null}

                  <div data-dock-control className="flex shrink-0 items-center">
                    {isDesktop ? (
                      <PlayerButton
                        label="Previous chapter"
                        onPress={playback.previous}
                        isDisabled={!canGoPrevious}
                        className="size-10 rounded-full"
                      >
                        <SkipBackIcon className="size-5" />
                      </PlayerButton>
                    ) : null}
                    <PlayerButton
                      label={`Skip back ${SKIP_BACK} seconds`}
                      onPress={() => playback.skip(-SKIP_BACK)}
                      className="size-10 rounded-full"
                    >
                      <RotateCcwIcon className="size-5 max-md:[&_text]:hidden" seconds={SKIP_BACK} />
                    </PlayerButton>
                    <PlayerButton
                      label={playing ? "Pause" : "Play"}
                      onPress={playback.toggle}
                      className="relative size-11 rounded-full"
                    >
                      <PlayPauseIcon playing={playing} className="size-6" />
                      <LoadingRing loading={loading} />
                    </PlayerButton>
                    <PlayerButton
                      label={`Skip forward ${SKIP_FORWARD} seconds`}
                      onPress={() => playback.skip(SKIP_FORWARD)}
                      className="size-10 rounded-full"
                    >
                      <RotateCwIcon className="size-5 max-md:[&_text]:hidden" seconds={SKIP_FORWARD} />
                    </PlayerButton>
                    {isDesktop ? (
                      <>
                        <PlayerButton
                          label="Next chapter"
                          onPress={playback.next}
                          isDisabled={!hasNext}
                          className="size-10 rounded-full"
                        >
                          <SkipForwardIcon className="size-5" />
                        </PlayerButton>
                        <PlayerButton label="Stop" onPress={() => playback.stop()} className="size-10 rounded-full">
                          <SquareIcon className="size-5" />
                        </PlayerButton>
                      </>
                    ) : null}
                  </div>
                </SwipeDock>
              </div>
            </motion.div>
          ) : null}
        </AnimatePresence>
      </div>
    </>
  )
}
