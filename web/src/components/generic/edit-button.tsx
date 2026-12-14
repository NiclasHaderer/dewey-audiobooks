import { cn } from "cn"
import { PencilIcon } from "lucide-react"
import { FC } from "react"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import { Button } from "@dewey/components/ui/button"

export const EditButton: FC<{
  onPress: () => void
  iconOnly?: boolean
  variant?: "secondary" | "ghost"
  className?: string
}> = ({ onPress, iconOnly = false, variant = "secondary", className }) => {
  const edit = useOnlineOnly(onPress)
  return (
    <Button
      variant={variant}
      aria-label={iconOnly ? "Edit" : undefined}
      onPress={edit.run}
      className={cn("max-sm:w-11 max-sm:px-0", className, edit.offlineClass)}
    >
      <PencilIcon className={iconOnly ? undefined : "sm:mr-2"} />
      {iconOnly ? null : <span className="max-sm:sr-only">Edit</span>}
    </Button>
  )
}
