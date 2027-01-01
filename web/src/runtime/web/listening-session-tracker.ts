import { v4 as newUuid } from "uuid"
import type { ListeningSession, UUID } from "@dewey/client"

const BREAK_MS = 10 * 60_000
const JUMP_MS = 5 * 60_000

type Session = Omit<ListeningSession, "startedAt" | "endedAt"> & { startedAt: number; endedAt: number }

// Groups listening into sessions. A long break, a jump or another book starts a new one. The Android app has its
// own copy in ListeningSessionTracker.kt.
export const createListeningSessionTracker = () => {
  let bookId: UUID | undefined
  let session: Session | undefined
  // A pause does not count as listened.
  let playing = false

  const goesOn = ({ endedAt, endPositionMs }: Session, positionMs: number, now: number) =>
    // A clock that is set back would end the session before it started.
    now >= endedAt && now - endedAt < BREAK_MS && Math.abs(positionMs - endPositionMs) < JUMP_MS

  return {
    update: (id: UUID, positionMs: number, now: number) => {
      if (id !== bookId) {
        bookId = id
        session = undefined
      }
      if (session && goesOn(session, positionMs, now)) {
        const listenedMs = session.listenedMs + (playing ? now - session.endedAt : 0)
        session = { ...session, endedAt: now, endPositionMs: positionMs, listenedMs }
      } else {
        session = {
          id: newUuid() as UUID,
          startedAt: now,
          endedAt: now,
          startPositionMs: positionMs,
          endPositionMs: positionMs,
          listenedMs: 0,
        }
      }
      playing = true
    },
    pause: () => {
      playing = false
    },
    // Empty until some of the book has played.
    current: (id: UUID): ListeningSession[] => {
      if (id !== bookId || !session?.listenedMs) return []
      const startedAt = new Date(session.startedAt).toISOString()
      return [{ ...session, startedAt, endedAt: new Date(session.endedAt).toISOString() }]
    },
  }
}
