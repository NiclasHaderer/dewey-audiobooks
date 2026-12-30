import { calcGeneratorDuration, MotionValue, spring, StartAnimation } from "motion/react"
import { RefCallback, useCallback } from "react"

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

const followers = new WeakMap<MotionValue<number>, Set<Follower>>()
// Adds an element that starts to follow a value while it glides.
const joins = new WeakMap<MotionValue<number>, (follower: Follower) => void>()

// Springs the value to a target with animations the browser's compositor plays, so they keep every frame while the main
// thread renders. motion only does that for values it creates itself for one element, and moves a shared value from
// JavaScript, frame by frame.
//
// The value itself does not change on the way, so nothing that subscribes to it runs. get() still returns where it is,
// and stop() or a drag takes over from there. The promise only resolves when the value arrives.
export const glide = async (value: MotionValue<number>, target: number, options: GlideOptions): Promise<void> => {
  if (value.get() === target && !options.velocity) return value.jump(target)
  return value.start(finish => {
    const velocity = options.velocity ?? value.getVelocity()
    const generator = spring({ keyframes: [value.get(), target], ...options, velocity })
    const samples: number[] = []
    const duration = calcGeneratorDuration(generator, SAMPLE_MS, undefined, samples)
    const animations: Animation[] = []

    // Null until the browser has drawn the first frame. All animations of one task start in the same one.
    const elapsed = () => Number(animations[0].currentTime)
    const position = () => generator.next(elapsed()).value

    const join = ({ element, style }: Follower) => {
      const animation = element.animate(
        samples.map(sample => ({ ...style(sample) })),
        { duration, fill: "both" }
      )
      const startTime = animations[0]?.startTime
      if (startTime != null) animation.startTime = startTime
      animation.onfinish = arrive
      animations.push(animation)
    }
    const end = () => {
      joins.delete(value)
      animations.forEach(animation => {
        animation.onfinish = null
        animation.cancel()
      })
    }
    const arrive = () => {
      // Before the animations go, because the elements would show their old position otherwise. Not set(), because that
      // counts the whole way as one step and leaves a huge velocity behind.
      value.jump(target, false)
      end()
      finish()
    }

    followers.get(value)?.forEach(join)
    if (animations.length === 0) return void arrive()
    joins.set(value, join)

    return {
      stop: () => {
        const current = position()
        const velocity = generator.velocity?.(elapsed()) ?? 0
        value.setWithVelocity(current - (velocity * SAMPLE_MS) / 1000, current, SAMPLE_MS)
        end()
      },
      liveValue: position,
      // motion's type asks for all playback controls, but a value only ever uses these two.
    } as Partial<ReturnType<StartAnimation>> as ReturnType<StartAnimation>
  })
}

// Styles an element by a value: directly while the value is set, such as by a finger, and on the compositor while it
// glides. The style function has to stay the same between renders unless its result changes. The ref cannot go on a
// motion component, because motion overwrites the transform of its elements, for example during a drag.
export const useGlideStyle = (
  value: MotionValue<number> | undefined,
  style: (value: number) => Style
): RefCallback<HTMLDivElement> =>
  useCallback(
    element => {
      if (!element || !value) return
      const follower = { element, style }
      const write = (latest: number) => void Object.assign(element.style, style(latest))
      const all = followers.get(value) ?? new Set()
      followers.set(value, all.add(follower))

      write(value.get())
      joins.get(value)?.(follower)
      const unsubscribe = value.on("change", write)
      return () => {
        all.delete(follower)
        unsubscribe()
      }
    },
    [value, style]
  )
