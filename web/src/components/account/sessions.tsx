import { cn } from "cn"
import { MonitorIcon, SmartphoneIcon, TabletIcon, TerminalIcon } from "lucide-react"
import { FC } from "react"
import { toast } from "sonner"
import { LoginSession, useSession } from "@dewey/client"
import { AppIcon } from "@dewey/components/icons/logo"
import { SettingsGroup, settingsRowPadding } from "@dewey/components/settings/settings-edit"
import { Badge } from "@dewey/components/ui/badge"
import { Button } from "@dewey/components/ui/button"
import { useEndSession, useSessions } from "@dewey/queries/session-queries"
import { describeDevice, DeviceKind } from "@dewey/utils/device"
import { timeAgo } from "@dewey/utils/utils"

const ICONS: Record<DeviceKind, FC<{ className?: string }>> = {
  app: AppIcon,
  phone: SmartphoneIcon,
  tablet: TabletIcon,
  computer: MonitorIcon,
  unknown: TerminalIcon,
}

export const Sessions = () => {
  const { data: sessions } = useSessions()
  const currentId = useSession(s => s.id)

  if (!sessions) return null

  return (
    <SettingsGroup title="Logged in on">
      {sessions.map(session => (
        <SessionRow key={session.id} session={session} isCurrent={session.id === currentId} />
      ))}
    </SettingsGroup>
  )
}

const SessionRow: FC<{ session: LoginSession; isCurrent: boolean }> = ({ session, isCurrent }) => {
  const endSession = useEndSession()
  const { name, kind } = describeDevice(session.userAgent)
  const Icon = ICONS[kind]

  const end = () => endSession.mutate(session.id, { onSuccess: () => toast.success(`Logged out ${name}`) })

  return (
    <li className={cn("flex h-14 items-center gap-3", settingsRowPadding)}>
      <Icon aria-hidden className="text-muted-foreground size-5 shrink-0" />
      <div className="flex min-w-0 grow flex-col">
        <span className="truncate text-sm">{name}</span>
        <span className="text-muted-foreground truncate text-xs">
          Active {timeAgo(session.lastUsedAt)}
          <span className="max-md:hidden">, logged in {new Date(session.createdAt).toLocaleDateString()}</span>
        </span>
      </div>
      {isCurrent ? (
        <Badge variant="secondary">This device</Badge>
      ) : (
        <Button
          variant="outline"
          size="sm"
          aria-label={`Log out ${name}`}
          isDisabled={endSession.isPending}
          onPress={end}
        >
          Log out
        </Button>
      )}
    </li>
  )
}
