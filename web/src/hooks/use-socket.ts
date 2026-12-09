import { useEffect, useEffectEvent, useState } from "react"
import type { ApiSocket } from "@dewey/client/generated/client"

const RECONNECT_MS = 2000

// Keeps a socket open while mounted and reopens it after it drops. It counts as connected from the first message on,
// and that message is flagged so a socket that starts with a snapshot can replace what the last connection left.
export const useSocket = <RECEIVE>(
  open: () => Promise<ApiSocket<never, RECEIVE>>,
  onMessage: (message: RECEIVE, first: boolean) => void
): boolean => {
  const [connected, setConnected] = useState(false)
  const openSocket = useEffectEvent(open)
  const receive = useEffectEvent(onMessage)

  useEffect(() => {
    let unmounted = false
    let close = () => {}
    let retry: ReturnType<typeof setTimeout> | undefined

    const reconnect = () => {
      setConnected(false)
      if (!unmounted) retry = setTimeout(() => void connect(), RECONNECT_MS)
    }

    const connect = async () => {
      const socket = await openSocket().catch(() => undefined)
      if (!socket) return reconnect()
      if (unmounted) return socket.close()
      close = () => socket.close()

      let first = true
      socket.onMessage(message => {
        receive(message, first)
        first = false
        setConnected(true)
      })
      socket.socket.addEventListener("close", reconnect)
    }

    void connect()
    return () => {
      unmounted = true
      clearTimeout(retry)
      close()
    }
  }, [])

  return connected
}
