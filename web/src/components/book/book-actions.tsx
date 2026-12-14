import { cn } from "cn"
import { CircleCheckIcon, CirclePlayIcon, RotateCcwIcon } from "lucide-react"
import { FC } from "react"
import { Book } from "@dewey/client"
import { BookDownloadItem } from "@dewey/components/book/book-download"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import {
  ContextMenuTarget,
  menuItem,
  ResourceActions,
  ResourceContextMenu,
  ResourceMenuProps,
} from "@dewey/components/generic/resource-actions"
import { useEditOpener } from "@dewey/components/settings/settings-edit"
import { DropdownMenuItem } from "@dewey/components/ui/dropdown-menu"
import { useBookDownload, useCanPlay } from "@dewey/downloads"
import { entityEditHref } from "@dewey/lib/entity-href"
import { playback, usePlayback } from "@dewey/playback"
import { useAutoMatchBook, useResetBookProgress, useSetBookFinished } from "@dewey/queries/resource-queries"

export const useBookActions = (book: Book) => {
  const isCurrentBook = usePlayback(s => s.book?.id === book.id)
  const isPlaying = usePlayback(s => !s.paused)
  const canPlay = useCanPlay(book.id)
  const setFinished = useSetBookFinished()
  const resetProgress = useResetBookProgress()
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
  }
}

// Every book tile renders this menu, so the editor is only fetched on first use instead of joining the first-load
// bundle.
const loadBookEdit = () => import("./book-edit").then(module => module.BookEditDialog)

// The book page shows play and played as buttons next to the menu; everywhere else they live in it.
const useBookMenu = (book: Book, withPlayback: boolean): ResourceMenuProps => {
  const actions = useBookActions(book)
  const autoMatch = useAutoMatchBook()
  const openEdit = useEditOpener()

  return {
    libraryId: book.libraryId,
    id: book.id,
    label: "book",
    autoMatch,
    onEdit: () => openEdit(entityEditHref("books", book.libraryId, book.id), loadBookEdit, { book }),
    leading: withPlayback ? (
      <>
        <DropdownMenuItem className={menuItem} isDisabled={actions.play.isDisabled} onAction={actions.play.run}>
          <CirclePlayIcon className="text-muted-foreground size-5" />
          {actions.play.label}
        </DropdownMenuItem>
        <DropdownMenuItem
          className={cn(menuItem, actions.finished.offlineClass)}
          isDisabled={actions.finished.isDisabled}
          onAction={actions.finished.run}
        >
          <CircleCheckIcon className="text-muted-foreground size-5" />
          {actions.finished.label}
        </DropdownMenuItem>
      </>
    ) : null,
    children: (
      <>
        <DropdownMenuItem
          className={cn(menuItem, actions.resetProgress.offlineClass)}
          isDisabled={actions.resetProgress.isDisabled}
          onAction={actions.resetProgress.run}
        >
          <RotateCcwIcon className="text-muted-foreground size-5" />
          {actions.resetProgress.label}
        </DropdownMenuItem>
        <BookDownloadItem book={book} />
      </>
    ),
  }
}

export const BookActionsMenu: FC<{ book: Book; withPlayback?: boolean; triggerClassName?: string }> = ({
  book,
  withPlayback = false,
  triggerClassName,
}) => (
  <ResourceActions {...useBookMenu(book, withPlayback)} triggerClassName={triggerClassName} placement="bottom start" />
)

export const BookContextMenu: FC<{ book: Book; target: ContextMenuTarget }> = ({ book, target }) => (
  <ResourceContextMenu {...useBookMenu(book, true)} target={target} />
)
