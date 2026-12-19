import { LoaderCircleIcon, SearchIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { FieldGroup } from "@dewey/components/input/field-line"
import { Button } from "@dewey/components/ui/button"

export const MetadataSearchBar: FC<{ onSearch: () => void; loading: boolean; children: ReactNode }> = ({
  onSearch,
  loading,
  children,
}) => (
  <div className="mb-4 flex flex-col gap-3 md:flex-row md:items-center md:gap-2">
    <FieldGroup className="md:flex md:grow md:gap-2 md:[&_label>span]:w-auto">{children}</FieldGroup>
    <Button variant="secondary" aria-label="Search" onPress={onSearch} className="max-md:h-10 md:size-8 md:px-0">
      {loading ? <LoaderCircleIcon className="animate-spin" /> : <SearchIcon />}
      <span className="md:hidden">Search</span>
    </Button>
  </div>
)
