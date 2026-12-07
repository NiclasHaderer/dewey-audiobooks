import { PlusIcon } from "lucide-react"
import { useMemo, useState } from "react"
import { Library } from "@dewey/client"
import { DataTable } from "@dewey/components/data-table/data-table"
import { DataTableToolbar } from "@dewey/components/data-table/data-table-toolbar"
import { libraryColumns } from "@dewey/components/library/library-columns"
import { LibraryForm } from "@dewey/components/library/library-form"
import { EditDialog, useEdit } from "@dewey/components/settings/settings-edit"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { DialogClose, DialogDescription, DialogFooter } from "@dewey/components/ui/dialog"
import { useDeleteLibrary, useLibraries } from "@dewey/queries/library-queries"

const libraryHref = (library: Library | "new") =>
  library === "new" ? "/settings/libraries/new" : `/settings/libraries/${library.id}`

export const LibraryManager = () => {
  const { data: libraries } = useLibraries()
  const edit = useEdit(libraryHref)
  const [libraryToDelete, setLibraryToDelete] = useState<Library | undefined>(undefined)
  const deleteLibrary = useDeleteLibrary()

  const onDelete = () => {
    if (!libraryToDelete) return
    deleteLibrary.mutate(libraryToDelete.id)
    setLibraryToDelete(undefined)
  }

  const columns = useMemo(() => libraryColumns({ onEdit: edit.open, onDelete: setLibraryToDelete }), [edit.open])

  return (
    <>
      <div className="flex min-h-0 flex-1 flex-col">
        <DataTable
          columns={columns}
          data={libraries ?? []}
          onRowClick={edit.open}
          emptyState="No library yet"
          toolbar={table => (
            <DataTableToolbar table={table} searchColumnId="name" searchPlaceholder="Filter libraries...">
              <Button size="sm" className="h-8" aria-label="Create new Library" onPress={() => edit.open("new")}>
                <PlusIcon />
                <span className="hidden sm:inline">Create new Library</span>
              </Button>
            </DataTableToolbar>
          )}
        />
      </div>
      {edit.item && (
        <EditDialog onClose={edit.close} className="sm:max-w-2xl sm:has-data-wide:max-w-[min(95vw,72rem)]">
          <LibraryForm library={edit.item === "new" ? undefined : edit.item} />
        </EditDialog>
      )}
      <TitledDialog
        isOpen={libraryToDelete !== undefined}
        onOpenChange={open => !open && setLibraryToDelete(undefined)}
        title={`Delete ${libraryToDelete?.name}?`}
        className="sm:max-w-sm"
      >
        <DialogDescription>
          This permanently deletes the library and every book, series and author in it. This cannot be undone.
        </DialogDescription>
        <DialogFooter className="mt-4">
          <DialogClose>Cancel</DialogClose>
          <Button variant="destructive" onPress={onDelete}>
            Delete library
          </Button>
        </DialogFooter>
      </TitledDialog>
    </>
  )
}
