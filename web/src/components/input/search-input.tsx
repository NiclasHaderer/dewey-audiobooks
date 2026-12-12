import { cn } from "cn"
import { SearchIcon } from "lucide-react"
import { ComponentProps, FC, ReactNode } from "react"
import { InputGroup, InputGroupAddon, InputGroupInput } from "@dewey/components/ui/input-group"

export const SearchInput: FC<
  ComponentProps<"input"> & { groupClassName?: string | undefined; rightIcon?: ReactNode | undefined }
> = ({ groupClassName, rightIcon, className, ...props }) => (
  <InputGroup
    className={cn(
      "group bg-popover dark:bg-popover focus-within:bg-accent dark:focus-within:bg-accent h-auto rounded-3xl! border-0 transition-colors has-[[data-slot=input-group-control]:focus-visible]:border-0 has-[[data-slot=input-group-control]:focus-visible]:ring-0",
      groupClassName
    )}
  >
    <InputGroupAddon>
      <SearchIcon className="mx-1 size-5" />
    </InputGroupAddon>
    <InputGroupInput
      placeholder="Search ..."
      className={cn("max-sm:placeholder:text-foreground/30 sm:placeholder:text-[0.9em]", className)}
      {...props}
    />
    {rightIcon ? <InputGroupAddon align="inline-end">{rightIcon}</InputGroupAddon> : null}
  </InputGroup>
)
