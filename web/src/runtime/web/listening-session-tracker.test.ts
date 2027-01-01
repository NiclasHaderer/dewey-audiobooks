import { expect, test } from "vitest"
import type { UUID } from "@dewey/client"
import { createListeningSessionTracker } from "./listening-session-tracker"

const DUNE = "00000000-0000-4000-8000-000000000001" as UUID
const MESSIAH = "00000000-0000-4000-8000-000000000002" as UUID
const MINUTE = 60_000

type Tracker = ReturnType<typeof createListeningSessionTracker>

const listen = (tracker: Tracker, at: number, positionMs: number, forMs: number, book = DUNE) => {
  for (let ms = 0; ms <= forMs; ms += 1_000) tracker.update(book, positionMs + ms, at + ms)
  tracker.pause()
}

const summary = (tracker: Tracker, book = DUNE) =>
  tracker.current(book).map(({ startedAt, endedAt, startPositionMs, endPositionMs, listenedMs }) => ({
    from: Date.parse(startedAt),
    to: Date.parse(endedAt),
    positions: [startPositionMs, endPositionMs],
    listenedMs,
  }))

test("a short pause and a skip stay in the session, and the pause does not count as listened", () => {
  const tracker = createListeningSessionTracker()
  listen(tracker, 0, 0, MINUTE)
  listen(tracker, 9 * MINUTE, 1.5 * MINUTE, MINUTE)

  expect(summary(tracker)).toEqual([{ from: 0, to: 10 * MINUTE, positions: [0, 2.5 * MINUTE], listenedMs: 2 * MINUTE }])
})

test("a long break and a jump each start a session", () => {
  const tracker = createListeningSessionTracker()
  listen(tracker, 0, 0, MINUTE)
  expect(summary(tracker)[0].from).toBe(0)
  listen(tracker, 12 * MINUTE, MINUTE, MINUTE)
  expect(summary(tracker)[0].from).toBe(12 * MINUTE)
  listen(tracker, 13 * MINUTE, 60 * MINUTE, MINUTE)
  expect(summary(tracker)[0].from).toBe(13 * MINUTE)
})

test("a session that goes on keeps its id", () => {
  const tracker = createListeningSessionTracker()
  listen(tracker, 0, 0, MINUTE)
  const [first] = tracker.current(DUNE)
  listen(tracker, MINUTE, MINUTE, MINUTE)
  expect(tracker.current(DUNE)[0].id).toBe(first.id)
})

test("a session only goes to its own book", () => {
  const tracker = createListeningSessionTracker()
  listen(tracker, 0, 0, MINUTE)

  expect(tracker.current(MESSIAH)).toEqual([])
  expect(tracker.current(DUNE)).toHaveLength(1)
})
