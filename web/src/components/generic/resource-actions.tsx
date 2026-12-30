import { cn } from "cn"
import { LoaderCircleIcon, MoreVerticalIcon, PencilIcon } from "lucide-react"
import { ComponentProps, FC, ReactNode, useState } from "react"
import { MenuTrigger, Pressable } from "react-aria-components"
import { toast } from "sonner"
import { UUID } from "@dewey/client"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import { Button } from "@dewey/components/ui/button"
import { ContextMenu, ContextMenuTrigger } from "@dewey/components/ui/context-menu"
import { DropdownMenu, DropdownMenuItem } from "@dewey/components/ui/dropdown-menu"
import { useEvent } from "@dewey/hooks/use-event"
import { useBreakpoint } from "@dewey/hooks/use-media-query"

export const menuItem = "gap-2.5 px-2.5 py-2 text-sm"

export interface AutoMatchMutation {
  mutateAsync: (variables: { libraryId: UUID; id: UUID }) => Promise<unknown>
  isPending: boolean
}

export interface ResourceMenuProps {
  libraryId: UUID
  id: UUID
  label: string
  autoMatch: AutoMatchMutation
  onEdit?: () => void
  leading?: ReactNode
  children?: ReactNode
}

export const ResourceMenuItems: FC<ResourceMenuProps> = ({
  libraryId,
  id,
  label,
  autoMatch,
  onEdit,
  leading,
  children,
}) => {
  const edit = useOnlineOnly(() => onEdit?.())
  const match = useOnlineOnly(() => {
    autoMatch
      .mutateAsync({ libraryId, id })
      .then(() => toast.success(`Matched ${label} metadata`))
      .catch(() => {})
  })
  return (
    <>
      {leading}
      {onEdit ? (
        <DropdownMenuItem className={cn(menuItem, edit.offlineClass)} onAction={edit.run}>
          Edit
        </DropdownMenuItem>
      ) : null}
      <DropdownMenuItem
        className={cn(menuItem, match.offlineClass)}
        isDisabled={autoMatch.isPending}
        onAction={match.run}
      >
        Auto match
      </DropdownMenuItem>
      {children}
    </>
  )
}

export const pageAction = "text-muted-foreground hover:text-foreground size-11 md:size-10"

// The page can stay mounted when Back leaves it, and its menu would stay open on top of the next one.
const useOpenUntilBack = () => {
  const [isOpen, onOpenChange] = useState(false)
  useEvent(window, "popstate", () => onOpenChange(false))
  return { isOpen, onOpenChange }
}

export const ResourceMenu: FC<ResourceMenuProps & { triggerClassName: string }> = ({ triggerClassName, ...menu }) => (
  <MenuTrigger {...useOpenUntilBack()}>
    <Button variant="ghost" size="icon" aria-label={`More ${menu.label} actions`} className={triggerClassName}>
      {menu.autoMatch.isPending ? (
        <LoaderCircleIcon className="size-5 animate-spin" />
      ) : (
        <MoreVerticalIcon className="size-5" />
      )}
    </Button>
    <DropdownMenu placement="bottom start" className="w-48">
      <ResourceMenuItems {...menu} />
    </DropdownMenu>
  </MenuTrigger>
)

// On mobile the row leads with one wide button: Edit, unless the page brings its own primary action, which then pushes
// Edit into the menu.
export const ResourceActions: FC<ResourceMenuProps & { onEdit: () => void; primary?: ReactNode }> = ({
  onEdit,
  primary,
  ...menu
}) => {
  const isDesktop = useBreakpoint("md")
  const edit = useOnlineOnly(onEdit)
  if (!isDesktop)
    return (
      <>
        {primary ?? (
          <Button variant="secondary" onPress={edit.run} className={cn("h-11 grow px-5", edit.offlineClass)}>
            <PencilIcon className="sm:mr-2" />
            Edit
          </Button>
        )}
        <ResourceMenu {...menu} onEdit={primary ? onEdit : undefined} triggerClassName={pageAction} />
      </>
    )
  return (
    <>
      {primary}
      <Button
        variant="ghost"
        size="icon"
        aria-label="Edit"
        onPress={edit.run}
        className={cn(pageAction, edit.offlineClass)}
      >
        <PencilIcon />
      </Button>
      <ResourceMenu {...menu} triggerClassName={pageAction} />
    </>
  )
}

// Opens a menu at the pointer on right-click or long press. The target must be focusable with an interactive role (a
// link or button), which React Aria's Pressable requires. The children only mount while the menu is open.
export type ContextMenuTarget = ComponentProps<typeof Pressable>["children"]

export const ResourceContextMenu: FC<{ target: ContextMenuTarget; children: ReactNode }> = ({ target, children }) => (
  <ContextMenuTrigger {...useOpenUntilBack()}>
    <Pressable>{target}</Pressable>
    <ContextMenu className="w-48">{children}</ContextMenu>
  </ContextMenuTrigger>
)
