import type { ListeningSession, UUID } from "@dewey/client"
import { isNetworkError } from "@dewey/client/api-error"
import { showUnsynced } from "@dewey/downloads/download-entries"
import type { PlayStates } from "../app-runtime"
import { host } from "../host"
import { type UnsentPosition, unsentPositions } from "./unsent-positions"

const withKept = (kept: ListeningSession[], sessions: ListeningSession[]) => [
  ...kept.filter(({ id }) => sessions.every(session => session.id !== id)),
  ...sessions,
]

const sending = new Map<UnsentPosition, Promise<void>>()

const sendNow = async (id: UUID, pending: UnsentPosition) => {
  await host().server.setBookProgress({ libraryId: pending.libraryId, id }, pending.progress)
  // A newer position may have come in while this one was on its way.
  if (unsentPositions.get(id) !== pending) return
  unsentPositions.remove(id)
  showUnsynced(id, undefined)
}

// Several parts of the page can ask for the same position at once, which then goes out only once.
const send = async (id: UUID) => {
  const pending = unsentPositions.get(id)
  if (!pending) return
  const sent = sending.get(pending) ?? sendNow(id, pending).finally(() => sending.delete(pending))
  sending.set(pending, sent)
  await sent
}

// Each position is kept until the server has it. Until then a downloaded book shows it instead of the server's copy.
// It is sent right away, next to being stored, because a page that closes gets no second chance.
export const webPlayStates: PlayStates = {
  setPosition: async (book, positionMs, sessions = []) => {
    const kept = unsentPositions.get(book.id)?.progress.sessions ?? []
    const progress = { positionMs, at: new Date().toISOString(), sessions: withKept(kept, sessions) }
    unsentPositions.set(book.id, { libraryId: book.libraryId, progress })
    showUnsynced(book.id, progress)
    try {
      await send(book.id)
      return "sent"
    } catch {
      return "kept"
    }
  },

  flush: ({ id }) => send(id),

  // Gives up once the server cannot be reached, but a position it refuses does not hold up the others.
  flushAll: async () => {
    await unsentPositions.load()
    let sent = 0
    for (const id of unsentPositions.bookIds()) {
      try {
        await send(id)
        sent++
      } catch (error) {
        if (isNetworkError(error)) throw error
      }
    }
    if (sent) await host().library.refreshPlayState()
  },
}
