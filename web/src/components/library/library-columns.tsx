import { PencilIcon, Trash2Icon } from "lucide-react"
import { FileScannerApiModel, Library, MetadataAgentApiModel } from "@dewey/client"
import { DataTableColumnDef } from "@dewey/components/data-table/data-table"
import { DataTableColumnHeader } from "@dewey/components/data-table/data-table-column-header"
import { DataTableRowActions } from "@dewey/components/data-table/data-table-row-actions"
import { DropdownMenuItem } from "@dewey/components/ui/dropdown-menu"
import { labelOf } from "@dewey/utils/label-of"

interface LibraryColumnsOptions {
  onEdit: (library: Library) => void
  onDelete: (library: Library) => void
  fileScanners: FileScannerApiModel[] | undefined
  metadataAgents: MetadataAgentApiModel[] | undefined
}

export const libraryColumns = ({
  onEdit,
  onDelete,
  fileScanners,
  metadataAgents,
}: LibraryColumnsOptions): DataTableColumnDef<Library>[] => [
  {
    accessorKey: "name",
    meta: { label: "Library" },
    header: ({ column }) => <DataTableColumnHeader column={column} title="Library" />,
    cell: ({ row }) => <span className="font-medium">{row.original.name}</span>,
  },
  {
    id: "preferEmbeddedMetadata",
    accessorFn: row => (row.preferEmbeddedMetadata ? "Local" : "Online"),
    meta: { label: "Metadata preference" },
    header: ({ column }) => <DataTableColumnHeader column={column} title="Metadata preference" />,
    filterFn: (row, id, value: string[]) => value.includes(row.getValue(id)),
  },
  {
    id: "metadataAgents",
    cell: ({ row }) => row.original.metadataAgents.map(s => labelOf(metadataAgents, s.name)).join(", "),
    meta: { label: "Metadata scanners" },
    header: "Metadata scanners",
    enableSorting: false,
  },
  {
    id: "fileScanners",
    cell: ({ row }) => row.original.fileScanners.map(s => labelOf(fileScanners, s.name)).join(", "),
    meta: { label: "File scanners" },
    header: "File scanners",
    enableSorting: false,
  },
  {
    accessorKey: "language",
    meta: { label: "Language" },
    header: ({ column }) => <DataTableColumnHeader column={column} title="Language" />,
    filterFn: (row, id, value: string[]) => value.includes(row.getValue(id)),
  },
  {
    id: "actions",
    cell: ({ row }) => (
      <DataTableRowActions className="justify-end">
        <DropdownMenuItem onAction={() => onEdit(row.original)}>
          <PencilIcon className="text-muted-foreground" />
          Edit
        </DropdownMenuItem>
        <DropdownMenuItem variant="destructive" onAction={() => onDelete(row.original)}>
          <Trash2Icon />
          Delete
        </DropdownMenuItem>
      </DataTableRowActions>
    ),
    enableSorting: false,
    enableHiding: false,
  },
]
