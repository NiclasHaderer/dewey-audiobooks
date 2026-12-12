export type WorkerJob = { dir: string[]; name: string } & (
  | { url: string; authorization: string }
  // Only written into a folder that already exists, so a write that lands after the folder was removed fails instead
  // of bringing it back.
  | { text: string }
)

export type WorkerRequest = WorkerJob & { id: number }

export type WorkerReply = { id: number } & (
  | { type: "progress"; fraction: number }
  | { type: "done" }
  | { type: "unauthorized" }
  | { type: "error"; error: string }
)
