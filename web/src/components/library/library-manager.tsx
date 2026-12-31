import { PlusIcon } from "lucide-react"
import { useMemo } from "react"
import { Library } from "@dewey/client"
import { DataTable } from "@dewey/components/data-table/data-table"
import { DataTableToolbar } from "@dewey/components/data-table/data-table-toolbar"
import { libraryColumns } from "@dewey/components/library/library-columns"
import { LibraryForm } from "@dewey/components/library/library-form"
import { EditDialog, useEdit } from "@dewey/components/settings/settings-edit"
import { TitledDialog } from "@dewey/components/titled-dialog"
import { Button } from "@dewey/components/ui/button"
import { DialogClose, DialogDescription, DialogFooter } from "@dewey/components/ui/dialog"
import { useDialog } from "@dewey/hooks/use-dialog"
import { href } from "@dewey/hrefs"
import { useDeleteLibrary, useLibraries } from "@dewey/queries/library-queries"
import { useFileScanners, useMetadataAgents } from "@dewey/queries/system-queries"

const libraryHref = (library: Library | "new") =>
  library === "new"
    ? href("/settings/libraries/new")
    : href("/settings/libraries/:libraryId", { libraryId: library.id })

export const LibraryManager = () => {
  const { data: libraries } = useLibraries()
  const edit = useEdit(libraryHref)
  const deleting = useDialog<Library>()
  const libraryToDelete = deleting.item
  const deleteLibrary = useDeleteLibrary()

  const { data: fileScanners } = useFileScanners()
  const { data: metadataAgents } = useMetadataAgents()

  const columns = useMemo(
    () => libraryColumns({ onEdit: edit.open, onDelete: deleting.open, fileScanners, metadataAgents }),
    [edit.open, deleting.open, fileScanners, metadataAgents]
  )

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
        <EditDialog key={edit.key} isOpen={edit.isOpen} onClose={edit.close} className="sm:max-w-2xl">
          <LibraryForm library={edit.item === "new" ? undefined : edit.item} />
        </EditDialog>
      )}
      {libraryToDelete && (
        <TitledDialog
          key={deleting.key}
          isOpen={deleting.isOpen}
          onOpenChange={open => !open && deleting.close()}
          title={`Delete ${libraryToDelete.name}?`}
          className="sm:max-w-sm"
        >
          <DialogDescription>
            This permanently deletes the library and every book, series and author in it. This cannot be undone.
          </DialogDescription>
          <DialogFooter className="mt-4">
            <DialogClose>Cancel</DialogClose>
            <Button
              variant="destructive"
              onPress={() => {
                deleteLibrary.mutate(libraryToDelete.id)
                deleting.close()
              }}
            >
              Delete library
            </Button>
          </DialogFooter>
        </TitledDialog>
      )}
    </>
  )
}
