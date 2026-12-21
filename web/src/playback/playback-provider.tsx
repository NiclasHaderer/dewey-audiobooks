import { FC, ReactNode, useEffect } from "react"
import { useLocation, useSearch } from "wouter"
import { runtime } from "@dewey/runtime"
import { usePreferences } from "@dewey/state/preferences"
import { withoutSearchParam } from "@dewey/utils/utils"
import { keeper } from "./book-keeper"
import { followBookEdits } from "./playback-actions"
import { usePlayback } from "./playback-store"

const copyOutputState = () => usePlayback.setState(runtime.audio.snapshot())

// Changes made while disconnected were missed, so start from the output's current state.
const connectOutput = () => {
  copyOutputState()
  return runtime.audio.subscribe(copyOutputState)
}

const useApplyPreferences = () => {
  const volume = usePreferences(s => s.volume)
  const speed = usePreferences(s => s.playbackSpeed)

  useEffect(() => runtime.audio.setVolume(volume), [volume])
  useEffect(() => runtime.audio.setSpeed(speed), [speed])
}

let restoreAttempted = false

const useRestorePlayback = () => {
  const [path, navigate] = useLocation()
  const search = useSearch()

  useEffect(() => {
    if (restoreAttempted || usePlayback.getState().book) return
    restoreAttempted = true
    void keeper.restore().then(restored => {
      if (!restored && new URLSearchParams(search).has("player"))
        navigate(withoutSearchParam(path, search, "player"), { replace: true })
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
}

// Only the lifecycle lives here; actions stay on `playback` so non-React code can call them.
export const PlaybackProvider: FC<{ children: ReactNode }> = ({ children }) => {
  useEffect(connectOutput, [])
  useEffect(() => keeper.connect(), [])
  useEffect(followBookEdits, [])
  useApplyPreferences()
  useRestorePlayback()
  return children
}
