import type { StoredBook } from "./offline-book-files"

export type DownloadOutcome<R> = { dir: string } & (
  { type: "ready"; record: R } | { type: "failed"; error: string } | { type: "cancelled" }
)

type Outcome = DownloadOutcome<StoredBook>

// Hands each download's outcome to whoever waits for it. A download can settle before its waiter is set, for example
// between a running download being listed and its waiter being set, so the outcome waits for it.
export const downloadOutcomes = () => {
  const waiting = new Map<
    string,
    { resolve: (record: StoredBook) => void; reject: (error: Error) => void; held?: unknown }
  >()
  const unclaimed = new Map<string, Outcome>()

  const deliver = (outcome: Outcome) => {
    const waiter = waiting.get(outcome.dir)
    if (!waiter) return void unclaimed.set(outcome.dir, outcome)
    waiting.delete(outcome.dir)
    if (outcome.type === "ready") waiter.resolve(outcome.record)
    else waiter.reject(new Error(outcome.type === "failed" ? outcome.error : "The download was cancelled"))
  }

  const settled = (dir: string) =>
    new Promise<StoredBook>((resolve, reject) => {
      waiting.set(dir, { resolve, reject })
      const outcome = unclaimed.get(dir)
      unclaimed.delete(dir)
      if (outcome) deliver(outcome)
    })

  // Keeps a value alive until the download settles. Returns false when it already has.
  const hold = (dir: string, value: unknown) => {
    const waiter = waiting.get(dir)
    if (waiter) waiter.held = value
    return !!waiter
  }

  return { deliver, settled, hold }
}
