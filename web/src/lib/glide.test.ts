import { MotionValue, motionValue } from "motion/react"
import { createElement, RefCallback } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { beforeEach, expect, test, vi } from "vitest"
import { glide, useGlideStyle } from "./glide"

const SPRING = { stiffness: 420, damping: 38, mass: 0.8 }
const CLOSED = 800

class FakeAnimation {
  currentTime: number | null = null
  startTime: number | null = null
  onfinish: (() => void) | null = null
  cancelled = false

  constructor(
    readonly keyframes: { transform: string }[],
    readonly duration: number
  ) {}

  cancel = () => {
    this.cancelled = true
    this.currentTime = null
  }

  playTo = (time: number) => {
    this.startTime ??= 0
    this.currentTime = time
    if (time >= this.duration) this.onfinish?.()
  }
}

class FakeElement {
  style: { transform?: string } = {}
  animations: FakeAnimation[] = []

  animate = (keyframes: { transform: string }[], { duration }: { duration: number }) => {
    const animation = new FakeAnimation(keyframes, duration)
    this.animations.push(animation)
    return animation
  }

  get animation() {
    return this.animations.at(-1)!
  }
}

const slide = (y: number) => ({ transform: `${y}` })

const follow = (value: MotionValue<number>) => {
  const element = new FakeElement()
  let ref: RefCallback<HTMLDivElement> | undefined
  const Component = () => {
    ref = useGlideStyle(value, slide)
    return null
  }
  renderToStaticMarkup(createElement(Component))
  const unfollow = ref!(element as unknown as HTMLDivElement) as () => void
  return { element, unfollow }
}

let y: MotionValue<number>

beforeEach(() => void (y = motionValue(CLOSED)))

test("a glide moves every element that follows the value and resolves when it arrives", async () => {
  const [sheet, nav] = [follow(y).element, follow(y).element]
  const arrived = vi.fn()

  const done = glide(y, 0, SPRING).then(arrived)
  expect(sheet.animation.keyframes).toEqual(nav.animation.keyframes)
  expect(sheet.animation.keyframes.at(0)).toEqual(slide(CLOSED))
  expect(sheet.animation.keyframes.at(-1)).toEqual(slide(0))
  sheet.animation.playTo(sheet.animation.duration)
  await done

  expect(arrived).toHaveBeenCalledOnce()
  expect(y.get()).toBe(0)
  for (const element of [sheet, nav]) {
    expect(element.style).toEqual(slide(0))
    expect(element.animation.cancelled).toBe(true)
  }
})

test("the value can be read on the way, and another glide continues from there", () => {
  const { element } = follow(y)
  void glide(y, 0, SPRING)
  element.animation.playTo(96)
  const middle = y.get()
  expect(middle).toBeGreaterThan(0)
  expect(middle).toBeLessThan(CLOSED)

  void glide(y, CLOSED, SPRING)

  expect(element.animations).toHaveLength(2)
  expect(Number(element.animation.keyframes[0].transform)).toBeCloseTo(middle)
  // It still moves up for a moment, because it keeps its speed.
  expect(Number(element.animation.keyframes[1].transform)).toBeLessThan(middle)
})

test("a stop leaves the elements where they are and never resolves", async () => {
  const { element } = follow(y)
  const arrived = vi.fn()
  void glide(y, 0, SPRING).then(arrived)
  element.animation.playTo(96)
  const middle = y.get()

  y.stop()
  await Promise.resolve()

  expect(y.get()).toBe(middle)
  expect(y.getVelocity()).toBeLessThan(0)
  expect(element.style).toEqual(slide(middle))
  expect(arrived).not.toHaveBeenCalled()
})

test("a stop before the first frame keeps the speed of the flick", () => {
  follow(y)
  y.setWithVelocity(CLOSED + 8, CLOSED, 8)
  void glide(y, 0, SPRING)

  y.stop()

  expect(y.getVelocity()).toBeCloseTo(-1000)
})

test("a glide that starts right after another one arrived does not overshoot", () => {
  const { element } = follow(y)
  void glide(y, 0, SPRING)
  element.animation.playTo(element.animation.duration)

  void glide(y, CLOSED, SPRING)

  const positions = element.animation.keyframes.map(({ transform }) => Number(transform))
  expect(Math.min(...positions)).toBe(0)
})

test("an element that starts to follow during a glide joins it in step", () => {
  const first = follow(y)
  void glide(y, 0, SPRING)
  first.element.animation.startTime = 1234
  first.element.animation.currentTime = 96

  const late = follow(y).element

  expect(late.animation.keyframes).toEqual(first.element.animation.keyframes)
  expect(late.animation.startTime).toBe(1234)
})

test("an element that stops following during a glide does not hold it up", async () => {
  const [left, stays] = [follow(y), follow(y)]
  const done = glide(y, 0, SPRING)
  left.unfollow()

  stays.element.animation.playTo(stays.element.animation.duration)
  await done

  expect(y.get()).toBe(0)
})

test("a value without followers and a value at its target arrive at once", async () => {
  await glide(y, 0, SPRING)
  expect(y.get()).toBe(0)
  await glide(y, 0, SPRING)
})
