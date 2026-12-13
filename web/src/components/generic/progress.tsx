import { cn } from "cn"
import { ComponentProps, FC } from "react"
import { Progress as UiProgress } from "@dewey/components/ui/progress"

export { ProgressValue } from "@dewey/components/ui/progress"

export const Progress: FC<ComponentProps<typeof UiProgress>> = ({ className, ...props }) => (
  <UiProgress className={cn("[&_[data-slot=progress-indicator]]:rounded-r-full", className)} {...props} />
)
