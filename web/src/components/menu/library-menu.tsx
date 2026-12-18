import { cn } from "cn"
import { CheckIcon, ChevronDownIcon, LibraryIcon, SettingsIcon } from "lucide-react"
import { FC } from "react"
import { Button, MenuTrigger } from "react-aria-components"
import { useLocation } from "wouter"
import { UUID } from "@dewey/client"
import { useOnlineOnlyNav } from "@dewey/components/generic/online-only"
import { LibraryAvatar } from "@dewey/components/library/library-avatar"
import { CollapsibleLabel } from "@dewey/components/menu/collapsible-label"
import {
  downloadsDestination,
  homeDestination,
  libraryDestinations,
  switchLibraryHref,
} from "@dewey/components/menu/library-nav"
import { librariesItem } from "@dewey/components/menu/settings-nav"
import { SideMenu } from "@dewey/components/menu/side-menu"
import {
  DropdownMenu,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
} from "@dewey/components/ui/dropdown-menu"
import { useCurrentLibraryId } from "@dewey/hooks/use-current-library"
import { useCurrentUser } from "@dewey/queries/current-user-queries"
import { useLibraries } from "@dewey/queries/library-queries"
import { setLastLibraryId } from "@dewey/state/last-library"
import { pluralize } from "@dewey/utils/utils"

export const LibraryMenu: FC<{ libraryId: UUID | undefined }> = ({ libraryId }) => {
  const libraries = useLibraries().data ?? []
  const library = libraries.find(entry => entry.id === libraryId)
  const isAdmin = useCurrentUser().data?.permissions.isAdmin ?? false
  const manage = useOnlineOnlyNav(librariesItem)
  const [pathname] = useLocation()
  const inLibrary = useCurrentLibraryId() !== undefined
  const destinations = [homeDestination, ...libraryDestinations(libraryId), downloadsDestination]

  const libraryName = library?.name ?? ""

  return (
    <SideMenu
      items={destinations}
      header={collapsed =>
        libraries.length > 1 ? (
          <MenuTrigger>
            <Button
              aria-label={collapsed ? libraryName : undefined}
              className={cn(
                "group hover:bg-muted focus-visible:bg-muted flex h-12 w-full cursor-pointer items-center gap-3 rounded-lg pl-4 text-left transition-[color,background-color,padding] duration-150 outline-none",
                collapsed ? "pr-0" : "pr-3"
              )}
            >
              <LibraryIcon className="text-muted-foreground size-4 shrink-0" />
              <CollapsibleLabel collapsed={collapsed}>
                <span className="truncate text-sm font-medium">{libraryName}</span>
                <ChevronDownIcon className="text-muted-foreground ml-auto size-4 shrink-0 transition-transform duration-200 group-aria-expanded:rotate-180" />
              </CollapsibleLabel>
            </Button>
            <DropdownMenu placement="bottom start" className="w-60">
              <DropdownMenuLabel>Libraries</DropdownMenuLabel>
              {libraries.map(entry => {
                const current = entry.id === libraryId
                return (
                  <DropdownMenuItem
                    key={entry.id}
                    // Outside a library the picker only decides where the library links lead
                    href={inLibrary ? switchLibraryHref(entry.id, pathname) : undefined}
                    onAction={inLibrary ? undefined : () => setLastLibraryId(entry.id)}
                    textValue={entry.name}
                    className="gap-2.5 rounded-lg px-2 py-1.5"
                  >
                    <LibraryAvatar name={entry.name} />
                    <span className="flex min-w-0 grow flex-col">
                      <span className={cn("truncate text-sm", current ? "font-semibold" : "font-medium")}>
                        {entry.name}
                      </span>
                      <span className="text-muted-foreground text-xs tabular-nums">
                        {pluralize(entry.bookCount, "book")}
                      </span>
                    </span>
                    {current ? <CheckIcon className="text-primary ml-auto size-4 shrink-0" /> : null}
                  </DropdownMenuItem>
                )
              })}
              {isAdmin && (
                <>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem
                    href={manage.href}
                    onAction={manage.onAction}
                    textValue="Manage libraries"
                    className={cn("text-muted-foreground gap-2.5 rounded-lg px-2 py-1.5", manage.offlineClass)}
                  >
                    <span className="flex size-7 shrink-0 items-center justify-center">
                      <SettingsIcon className="size-4" />
                    </span>
                    <span className="text-sm font-medium">Manage libraries</span>
                  </DropdownMenuItem>
                </>
              )}
            </DropdownMenu>
          </MenuTrigger>
        ) : (
          <div className={cn("flex h-12 items-center gap-3 pl-4", collapsed ? "pr-0" : "pr-3")}>
            <LibraryIcon className="text-muted-foreground size-4 shrink-0" />
            <CollapsibleLabel collapsed={collapsed}>
              <span className="truncate text-sm font-medium">{libraryName}</span>
            </CollapsibleLabel>
          </div>
        )
      }
    />
  )
}
