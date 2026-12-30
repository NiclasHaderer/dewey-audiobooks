import { cn } from "cn"
import { FC, ReactNode } from "react"
import { Dialog as UIDialog, DialogHeader, DialogTitle } from "@dewey/components/ui/dialog"
import { useCloseOnBack } from "@dewey/hooks/use-close-on-back"

export const TitledDialog: FC<{
  isOpen: boolean
  onOpenChange: (open: boolean) => void
  title: ReactNode
  className?: string
  children: ReactNode
}> = ({ isOpen, onOpenChange, title, className, children }) => {
  useCloseOnBack(isOpen, () => onOpenChange(false))
  return (
    <UIDialog isOpen={isOpen} onOpenChange={onOpenChange} className={cn("sm:max-w-2xl", className)}>
      <DialogHeader>
        <DialogTitle>{title}</DialogTitle>
      </DialogHeader>
      <div className="min-w-0">{children}</div>
    </UIDialog>
  )
}
