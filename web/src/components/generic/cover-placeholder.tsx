import { cn } from "cn"
import { ImageOffIcon, LayersIcon, UserIcon } from "lucide-react"
import { FC } from "react"

export type PlaceholderKind = "cover" | "person" | "series"

const ICONS = { cover: ImageOffIcon, person: UserIcon, series: LayersIcon }

export const CoverPlaceholder: FC<{ kind?: PlaceholderKind; className?: string; iconClassName?: string }> = ({
  kind = "cover",
  className,
  iconClassName,
}) => {
  const Icon = ICONS[kind]
  return (
    <div
      aria-hidden
      className={cn(
        "text-muted-foreground flex shrink-0 items-center justify-center bg-black/12 dark:bg-black/45",
        className
      )}
    >
      <Icon className={cn("size-6", iconClassName)} />
    </div>
  )
}
