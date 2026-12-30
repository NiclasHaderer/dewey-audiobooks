import { useEffect, useEffectEvent, useState } from "react"
import { runtime } from "@dewey/runtime"

/** For what opens on top of a page without being a page itself. The page can stay mounted when the user leaves it. */
export const useCloseOnBack = (isOpen: boolean, close: () => void) => {
  const onBack = useEffectEvent(close)
  useEffect(() => (isOpen ? runtime.navigation.closeOnBack(() => onBack()) : undefined), [isOpen])
}

export const useOpenUntilBack = () => {
  const [isOpen, onOpenChange] = useState(false)
  useCloseOnBack(isOpen, () => onOpenChange(false))
  return { isOpen, onOpenChange }
}
