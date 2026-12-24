import { MotionValue, spring } from "motion/react"
import { RefObject, useLayoutEffect, useRef } from "react"

type Style = { transform?: string; opacity?: number }

interface Follower {
  element: HTMLElement
  style: (value: number) => Style
}

export interface GlideOptions {
  stiffness: number
  damping: number
  mass?: number
  // In units per second. Defaults to how fast the value is moving already.
  velocity?: number
}

// Two samples per frame at 60 Hz, so the straight lines between them still look like a curve at 120 Hz.
const SAMPLE_MS = 8
const MAX_SAMPLES = 250

const sampleSpring = (from: number, to: number, options: GlideOptions): number[] => {
  const generator = spring({ keyframes: [from, to], ...options })
  const samples = [from]
  while (samples.length < MAX_SAMPLES) {
    const { value, done } = generator.next(samples.length * SAMPLE_MS)
    if (done) break
    samples.push(value)
  }
  samples.push(to)
  return samples
}

const sampleAt = (samples: number[], elapsed: number): number => {
  const position = Math.min(Math.max(elapsed / SAMPLE_MS, 0), samples.length - 1)
  const index = Math.floor(position)
  const next = Math.min(index + 1, samples.length - 1)
  return samples[index] + (samples[next] - samples[index]) * (position - index)
}

const allFollowers = new WeakMap<MotionValue<number>, Set<Follower>>()

const followersOf = (value: MotionValue<number>) => {
  const existing = allFollowers.get(value)
  if (existing) return existing
  const created = new Set<Follower>()
  allFollowers.set(value, created)
  return created
}

interface Run {
  join: (follower: Follower) => void
  leave: (follower: Follower) => void
}

const runs = new WeakMap<MotionValue<number>, Run>()

// Springs the value to a target with animations the browser's compositor plays, so they keep every frame while the main
// thread renders. motion only does that for values it creates itself for one element, and moves a shared value from
// JavaScript, frame by frame.
//
// The value itself does not change on the way, so nothing that subscribes to it runs. get() still returns where it is,
// and stop() or a drag takes over from there. The promise only resolves when the value arrives.
export const glide = (value: MotionValue<number>, target: number, options: GlideOptions): Promise<void> =>
  new Promise(resolve => {
    if (value.get() === target && !options.velocity) {
      value.jump(target)
      resolve()
      return
    }
    value.run(finish => {
      const samples = sampleSpring(value.get(), target, {
        ...options,
        velocity: options.velocity ?? value.getVelocity(),
      })
      const animations = new Map<Follower, Animation>()
      // Null until the browser has drawn the first frame. All animations of one task start in the same one.
      const elapsed = () => {
        const [first] = animations.values()
        return Number(first?.currentTime ?? 0)
      }

      const end = () => {
        runs.delete(value)
        animations.forEach(animation => {
          animation.onfinish = null
          animation.cancel()
        })
        animations.clear()
      }
      const arrive = () => {
        // Before the animations go, because the elements would show their old position otherwise.
        value.set(target)
        end()
        finish()
        resolve()
      }

      const join = (follower: Follower) => {
        const [first] = animations.values()
        const animation = follower.element.animate(
          samples.map(sample => ({ ...follower.style(sample) })),
          { duration: (samples.length - 1) * SAMPLE_MS, fill: "both" }
        )
        if (first?.startTime != null) animation.startTime = first.startTime
        animation.onfinish = arrive
        animations.set(follower, animation)
      }
      const leave = (follower: Follower) => {
        const animation = animations.get(follower)
        if (!animation) return
        if (animations.size === 1) return arrive()
        animation.onfinish = null
        animation.cancel()
        animations.delete(follower)
      }

      followersOf(value).forEach(join)
      if (animations.size === 0) {
        arrive()
        return
      }
      runs.set(value, { join, leave })

      return {
        stop: () => {
          const now = elapsed()
          value.setWithVelocity(sampleAt(samples, now - SAMPLE_MS), sampleAt(samples, now), SAMPLE_MS)
          end()
        },
        liveValue: () => sampleAt(samples, elapsed()),
        // motion's type asks for all playback controls, but a value only ever uses these two.
      } as unknown as ReturnType<Parameters<typeof value.run>[0]>
    })
  })

// Styles an element by a value: directly while the value is set, such as by a finger, and on the compositor while it
// glides.
export const follow = (value: MotionValue<number>, element: HTMLElement, style: (value: number) => Style) => {
  const follower = { element, style }
  const write = (latest: number) => void Object.assign(element.style, style(latest))

  write(value.get())
  const unsubscribe = value.on("change", write)
  followersOf(value).add(follower)
  runs.get(value)?.join(follower)
  return () => {
    runs.get(value)?.leave(follower)
    followersOf(value).delete(follower)
    unsubscribe()
  }
}

// The style function has to stay the same between renders unless its result changes. The ref cannot go on a
// motion component, because motion overwrites the transform of its elements, for example during a drag.
export const useGlideStyle = (
  value: MotionValue<number> | undefined,
  style: (value: number) => Style
): RefObject<HTMLDivElement | null> => {
  const ref = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    if (ref.current && value) return follow(value, ref.current, style)
  }, [value, style])
  return ref
}
