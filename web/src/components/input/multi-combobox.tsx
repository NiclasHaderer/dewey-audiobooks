import { ReactNode, useState } from "react"
import { useFilter } from "react-aria-components"
import { FieldRow } from "@dewey/components/input/field-line"
import {
  Combobox,
  ComboboxChip,
  ComboboxChipList,
  ComboboxChips,
  ComboboxChipsInput,
  ComboboxContent,
  ComboboxEmpty,
  ComboboxItem,
  ComboboxList,
} from "@dewey/components/ui/combobox"
import { useCloseOnBack } from "@dewey/hooks/use-close-on-back"

interface Option<K extends string> {
  id: K
  label: string
}

const CREATE_KEY = "__create__"

export const MultiCombobox = <K extends string>({
  label,
  options,
  value,
  onChange,
  onCreate,
  labelClassName,
  leftIcon,
  chipExtra,
}: {
  label: string
  options: Option<K>[]
  value: K[]
  onChange: (value: K[]) => void
  onCreate?: ((label: string) => Promise<K>) | undefined
  labelClassName?: string | undefined
  leftIcon?: ReactNode | undefined
  chipExtra?: ((id: K) => ReactNode) | undefined
}) => {
  const [query, setQuery] = useState("")
  const { contains } = useFilter({ sensitivity: "base" })
  const trimmed = query.trim()
  const trimmedLower = trimmed.toLowerCase()
  const showCreate =
    !!onCreate && trimmed.length > 0 && !options.some(option => option.label.toLowerCase() === trimmedLower)

  // A combobox cannot be closed from outside, but it closes when its input loses the focus.
  const [isOpen, setIsOpen] = useState(false)
  useCloseOnBack(isOpen, () => (document.activeElement as HTMLElement | null)?.blur())

  const handleChange = async (keys: (string | number)[]) => {
    const ids = keys.map(String)
    setQuery("")
    if (!ids.includes(CREATE_KEY)) return onChange(ids as K[])
    const rest = ids.filter(id => id !== CREATE_KEY) as K[]
    const created = await onCreate!(trimmed)
    onChange([...rest, created])
  }

  return (
    <FieldRow label={label} labelClassName={labelClassName}>
      <Combobox
        className="w-full"
        selectionMode="multiple"
        value={value}
        onChange={keys => void handleChange(keys)}
        inputValue={query}
        onInputChange={setQuery}
        defaultFilter={(text, input) => contains(text, input.trim())}
        allowsEmptyCollection
        onOpenChange={setIsOpen}
      >
        <ComboboxChips>
          {leftIcon ? <span className="text-muted-foreground flex items-center [&_svg]:size-4">{leftIcon}</span> : null}
          <ComboboxChipList<Option<K>>>
            {option => (
              <ComboboxChip id={option.id} className="max-w-full">
                <span className="min-w-0 truncate">{option.label}</span>
                {chipExtra?.(option.id)}
              </ComboboxChip>
            )}
          </ComboboxChipList>
          <ComboboxChipsInput placeholder={value.length ? undefined : label} className="max-md:placeholder:opacity-0" />
        </ComboboxChips>
        <ComboboxContent>
          <ComboboxList renderEmptyState={() => <ComboboxEmpty>Nothing found</ComboboxEmpty>}>
            {options.map(option => (
              <ComboboxItem key={option.id} id={option.id} value={option}>
                {option.label}
              </ComboboxItem>
            ))}
            {showCreate ? (
              <ComboboxItem id={CREATE_KEY} textValue={trimmed}>
                Create "{trimmed}"
              </ComboboxItem>
            ) : null}
          </ComboboxList>
        </ComboboxContent>
      </Combobox>
    </FieldRow>
  )
}
