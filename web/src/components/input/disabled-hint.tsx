import { FC, useEffect, useState } from "react"
import { Tooltip, TooltipTrigger } from "@dewey/components/ui/tooltip"

/** Covers disabled controls to explain them. Tooltips ignore touch, so a tap has to open and close it by hand. */
export const DisabledHint: FC<{ children: string }> = ({ children }) => {
  const [isOpen, setIsOpen] = useState(false)

  useEffect(() => {
    if (!isOpen) return
    const close = () => setIsOpen(false)
    document.addEventListener("pointerdown", close)
    return () => document.removeEventListener("pointerdown", close)
  }, [isOpen])

  return (
    <TooltipTrigger isOpen={isOpen} onOpenChange={setIsOpen}>
      <button
        type="button"
        aria-label="Why is this disabled?"
        onClick={() => setIsOpen(true)}
        className="focus-visible:ring-ring/50 absolute inset-0 cursor-help rounded-xl outline-none focus-visible:ring-3"
      />
      <Tooltip>{children}</Tooltip>
    </TooltipTrigger>
  )
}
