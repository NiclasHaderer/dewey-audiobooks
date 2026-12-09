import { useCallback, useState } from "react"

// Closing keeps the item so the dialog still has its content while it animates out. Each open gets a fresh key, so
// no state carries over from the previous use, not even when it reopens before the exit animation has finished.
export const useDialog = <T>() => {
  const [state, setState] = useState<{ item?: T; isOpen: boolean; key: number }>({ isOpen: false, key: 0 })
  const open = useCallback((item: T) => setState(({ key }) => ({ item, isOpen: true, key: key + 1 })), [])
  const close = useCallback(() => setState(state => ({ ...state, isOpen: false })), [])
  return { ...state, open, close }
}
