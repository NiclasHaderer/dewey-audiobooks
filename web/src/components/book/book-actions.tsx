import { cn } from "cn"
import { FC, ReactNode } from "react"
import { Book } from "@dewey/client"
import { BookDownloadItem } from "@dewey/components/book/book-download"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import {
  AutoMatchMutation,
  ContextMenuTarget,
  menuItem,
  ResourceActions,
  ResourceContextMenu,
  ResourceMenu,
  ResourceMenuItems,
  ResourceMenuProps,
} from "@dewey/components/generic/resource-actions"
import { useEditOpener } from "@dewey/components/settings/settings-edit"
import { DropdownMenuItem } from "@dewey/components/ui/dropdown-menu"
import { useBookDownload, useCanPlay } from "@dewey/downloads"
import { useTouch } from "@dewey/hooks/use-media-query"
import { entityEditHref } from "@dewey/lib/entity-href"
import { playback, usePlayback } from "@dewey/playback"
import {
  useAutoMatchBook,
  useDismissBook,
  useResetBookProgress,
  useSetBookFinished,
} from "@dewey/queries/resource-queries"

export const useBookActions = (book: Book) => {
  const isCurrentBook = usePlayback(s => s.book?.id === book.id)
  const isPlaying = usePlayback(s => !s.paused)
  const canPlay = useCanPlay(book.id)
  const setFinished = useSetBookFinished()
  const resetProgress = useResetBookProgress()
  const dismissBook = useDismissBook()
  const target = { libraryId: book.libraryId, bookId: book.id }
  const isFinished = book.status === "FINISHED"
  const inProgress = book.status === "IN_PROGRESS" && book.durationMs > 0
  const worksOffline = useBookDownload(book.id)?.state === "ready"
  const toggleFinished = useOnlineOnly(
    () => setFinished.mutate({ libraryId: book.libraryId, id: book.id, finished: !isFinished }),
    worksOffline
  )
  const reset = useOnlineOnly(() => {
    resetProgress.mutate({ libraryId: book.libraryId, id: book.id })
    // Otherwise the running playback keeps its position and syncs it straight back.
    if (isCurrentBook) void playback.play(target, { at: 0, autoplay: isPlaying })
  }, worksOffline)
  const dismiss = useOnlineOnly(() => dismissBook.mutate({ libraryId: book.libraryId, id: book.id }))

  return {
    play: {
      label: isCurrentBook || inProgress ? "Resume" : "Play",
      isDisabled: book.durationMs === 0 || !canPlay,
      run: () => void playback.play(target),
    },
    finished: {
      isFinished,
      label: isFinished ? "Mark as unplayed" : "Mark as played",
      isDisabled: setFinished.isPending,
      ...toggleFinished,
    },
    resetProgress: {
      label: "Reset progress",
      isDisabled: resetProgress.isPending || (book.positionMs === 0 && book.status === "UNPLAYED"),
      ...reset,
    },
    dismiss: {
      label: "Remove from continue listening",
      isDisabled: dismissBook.isPending,
      ...dismiss,
    },
  }
}

// Every book tile renders this menu, so the editor is only fetched on first use instead of joining the first-load
// bundle.
const loadBookEdit = () => import("./book-edit").then(module => module.BookEditDialog)

// The book page shows play and played as buttons next to the menu, so only tiles and rows put them in the menu.
const useBookMenu = (
  book: Book,
  dismissable: boolean,
  autoMatch: AutoMatchMutation
): { menu: ResourceMenuProps & { onEdit: () => void }; playback: ReactNode } => {
  const actions = useBookActions(book)
  const openEdit = useEditOpener()

  return {
    menu: {
      libraryId: book.libraryId,
      id: book.id,
      label: "book",
      autoMatch,
      onEdit: () => openEdit(entityEditHref("books", book.libraryId, book.id), loadBookEdit, { book }),
      children: (
        <>
          <DropdownMenuItem
            className={cn(menuItem, actions.resetProgress.offlineClass)}
            isDisabled={actions.resetProgress.isDisabled}
            onAction={actions.resetProgress.run}
          >
            {actions.resetProgress.label}
          </DropdownMenuItem>
          <BookDownloadItem book={book} />
        </>
      ),
    },
    playback: (
      <>
        <DropdownMenuItem className={menuItem} isDisabled={actions.play.isDisabled} onAction={actions.play.run}>
          {actions.play.label}
        </DropdownMenuItem>
        <DropdownMenuItem
          className={cn(menuItem, actions.finished.offlineClass)}
          isDisabled={actions.finished.isDisabled}
          onAction={actions.finished.run}
        >
          {actions.finished.label}
        </DropdownMenuItem>
        {dismissable ? (
          <DropdownMenuItem
            className={cn(menuItem, actions.dismiss.offlineClass)}
            isDisabled={actions.dismiss.isDisabled}
            onAction={actions.dismiss.run}
          >
            {actions.dismiss.label}
          </DropdownMenuItem>
        ) : null}
      </>
    ),
  }
}

export const BookPageActions: FC<{ book: Book; primary: ReactNode }> = ({ book, primary }) => (
  <ResourceActions {...useBookMenu(book, false, useAutoMatchBook()).menu} primary={primary} />
)

type BookActionsMenuProps = { book: Book; dismissable?: boolean; className: string }

// Shown on hover, because on touch the book's context menu (long press) replaces it.
export const BookActionsMenu: FC<BookActionsMenuProps> = props => (useTouch() ? null : <HoverActionsMenu {...props} />)

const HoverActionsMenu: FC<BookActionsMenuProps> = ({ book, dismissable = false, className }) => {
  const { menu, playback } = useBookMenu(book, dismissable, useAutoMatchBook())
  return (
    <ResourceMenu
      {...menu}
      leading={playback}
      triggerClassName={cn(
        "text-muted-foreground hover:text-foreground opacity-0 focus-visible:opacity-100 aria-expanded:opacity-100 [&_svg]:size-4!",
        className
      )}
    />
  )
}

// Every tile has this menu, and its hooks follow playback, downloads and the network. In a component of their own they
// only run while the menu is open. On touch, where tiles have no hover menu, pressing play then renders no other tile again.
const BookContextMenuItems: FC<{ book: Book; dismissable: boolean; autoMatch: AutoMatchMutation }> = ({
  book,
  dismissable,
  autoMatch,
}) => {
  const { menu, playback } = useBookMenu(book, dismissable, autoMatch)
  return <ResourceMenuItems {...menu} leading={playback} />
}

export const BookContextMenu: FC<{ book: Book; dismissable?: boolean; target: ContextMenuTarget }> = ({
  book,
  dismissable = false,
  target,
}) => {
  // A match outlives the menu it was started from, and a menu opened again meanwhile must not start another one.
  const autoMatch = useAutoMatchBook()
  return (
    <ResourceContextMenu target={target}>
      <BookContextMenuItems book={book} dismissable={dismissable} autoMatch={autoMatch} />
    </ResourceContextMenu>
  )
}
