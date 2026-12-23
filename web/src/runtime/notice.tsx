import { LucideIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { toast } from "sonner"

interface NoticeProps {
  // A notice replaces the one before with the same id.
  id: string
  Icon: LucideIcon
  title: string
  text: string
  buttons: (dismiss: () => void) => ReactNode
}

const Notice: FC<Omit<NoticeProps, "id" | "buttons"> & { children: ReactNode }> = ({ Icon, title, text, children }) => (
  <div className="bg-popover text-popover-foreground relative left-1/2 flex w-md max-w-[calc(100vw-2rem)] -translate-x-1/2 gap-4 rounded-2xl border p-5 shadow-lg">
    <div className="bg-primary/10 text-primary flex size-12 shrink-0 items-center justify-center rounded-full">
      <Icon className="size-6" />
    </div>
    <div className="min-w-0 grow">
      <p className="text-lg font-semibold">{title}</p>
      <p className="text-muted-foreground mt-1">{text}</p>
      <div className="mt-4 flex justify-end gap-2">{children}</div>
    </div>
  </div>
)

// Stays until the user answers it.
export const showNotice = ({ id, buttons, ...notice }: NoticeProps) =>
  toast.custom(() => <Notice {...notice}>{buttons(() => toast.dismiss(id))}</Notice>, {
    id,
    duration: Infinity,
    className: "w-full",
  })
