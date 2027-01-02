import { ArrowLeftIcon, XIcon, FolderIcon, GlobeIcon, LanguagesIcon, LibraryIcon } from "lucide-react"
import { FC, useState } from "react"
import { FileScannerApiModel, Library, MetadataAgentApiModel, MetadataLanguage, MetadataRegion } from "@dewey/client"
import { FolderManager } from "@dewey/components/file-manager"
import { FieldGroup } from "@dewey/components/input/field-line"
import { InputError } from "@dewey/components/input/input-error"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { PriorityList, PriorityListCheckbox } from "@dewey/components/input/priority-list"
import { SelectLine } from "@dewey/components/input/select-line"
import { EditBody, useEditDone, useEditInPage } from "@dewey/components/settings/settings-edit"
import { Button } from "@dewey/components/ui/button"
import { DialogClose } from "@dewey/components/ui/dialog"
import { useCloseOnBack } from "@dewey/hooks/use-close-on-back"
import { Form, useForm } from "@dewey/hooks/use-form"
import { useTouch } from "@dewey/hooks/use-media-query"
import { useCreateLibrary, useUpdateLibrary } from "@dewey/queries/library-queries"
import { useFileScanners, useMetadataAgents } from "@dewey/queries/system-queries"
import { changedFields } from "@dewey/utils/changed-fields"
import { unique } from "@dewey/utils/utils"

// The `satisfies Record<MetadataLanguage, ...>` forces every union member to be
// listed (missing -> "property missing", typo/extra -> "unknown property").
const LANGUAGES = Object.keys({
  Spanish: 0,
  English: 0,
  German: 0,
  French: 0,
  Italian: 0,
  Danish: 0,
  Finnish: 0,
  Norwegian: 0,
  Swedish: 0,
  Russian: 0,
} satisfies Record<MetadataLanguage, unknown>) as MetadataLanguage[]

const REGIONS = Object.keys({
  AU: 0,
  CA: 0,
  DE: 0,
  ES: 0,
  FR: 0,
  IN: 0,
  IT: 0,
  JP: 0,
  US: 0,
  UK: 0,
} satisfies Record<MetadataRegion, unknown>) as MetadataRegion[]

type LibraryFormValues = {
  name: string
  language: MetadataLanguage | ""
  region: MetadataRegion | ""
  preferEmbeddedMetadata: boolean
  folders: string[]
  metadataAgents: MetadataAgentApiModel[]
  fileScanners: FileScannerApiModel[]
  combineMetadataAgentFields: boolean
  combineFileScannerFields: boolean
  icon: string | null
}

const EMPTY: LibraryFormValues = {
  name: "",
  language: "",
  region: "",
  preferEmbeddedMetadata: false,
  folders: [],
  metadataAgents: [],
  fileScanners: [],
  combineMetadataAgentFields: false,
  combineFileScannerFields: false,
  icon: null,
}

const names = (scanners: { name: string }[]) => scanners.map(({ name }) => ({ name }))

/** The server sends scanners with their labels but takes only their names. */
const toUpdate = <T extends Pick<LibraryFormValues, "metadataAgents" | "fileScanners">>(library: T) => ({
  ...library,
  metadataAgents: names(library.metadataAgents),
  fileScanners: names(library.fileScanners),
})

/** Label column wide enough for "Metadata scanners" */
const LABEL = "md:w-36 md:text-sm md:leading-8"

export const LibraryForm: FC<{ library?: Library }> = ({ library }) => {
  const { data: availableAgents } = useMetadataAgents()
  const { data: fileScanners } = useFileScanners()
  const [isFolderStep, setIsFolderStep] = useState(false)
  useCloseOnBack(isFolderStep, () => setIsFolderStep(false))
  const createLibrary = useCreateLibrary()
  const updateLibrary = useUpdateLibrary()
  const done = useEditDone()
  const inPage = useEditInPage()
  const isTouch = useTouch()
  // The library as it was when the form opened. Changes are diffed against this copy and not the live list,
  // where a refetch during the edit would make fields the user never touched look modified.
  const [original] = useState(library)

  const form = useForm<LibraryFormValues>(original ?? EMPTY, {
    keepWhitespace: ["folders"],
    validate: {
      name: (name: string) => name.length > 0 || "Name is required",
      language: (language: string) => language.length > 0 || "Language is required",
      region: (region: string) => region.length > 0 || "Region is required",
      folders: (folders: string[]) => folders.length > 0 || "At least one folder is required",
      fileScanners: (fileScanners: FileScannerApiModel[]) =>
        fileScanners.length > 0 || "At least one file scanner is required",
    },
  })

  const onSubmit = ({ language, region, ...values }: LibraryFormValues) => {
    if (!isFolderStep) return setIsFolderStep(true)
    if (!language || !region) return
    const handlers = { onSuccess: done }
    const submitted = toUpdate({ ...values, language, region })
    if (original)
      updateLibrary.mutate({ id: original.id, library: changedFields(toUpdate(original), submitted) }, handlers)
    else createLibrary.mutate(submitted, handlers)
  }

  const settings = (
    <FieldGroup>
      <ManagedInput
        label="Library name"
        labelClassName={LABEL}
        name="name"
        leftIcon={<LibraryIcon />}
        placeholder="Enter a name for the library"
        autoFocus={!isTouch}
      />
      <PriorityList
        title="File scanners"
        labelClassName={LABEL}
        description="Drag the source you trust most to the top."
        name="fileScanners"
        combineName="combineFileScannerFields"
        options={fileScanners ?? []}
      />
      <PriorityList
        title="Metadata scanners"
        labelClassName={LABEL}
        description="Drag the provider you trust most to the top."
        name="metadataAgents"
        combineName="combineMetadataAgentFields"
        options={availableAgents ?? []}
      >
        <PriorityListCheckbox name="preferEmbeddedMetadata" label="Prefer local to online metadata" />
      </PriorityList>
      <SelectLine
        label="Language"
        labelClassName={LABEL}
        icon={<LanguagesIcon />}
        name="language"
        title={"Language"}
        options={LANGUAGES}
      />
      <SelectLine
        label="Region"
        labelClassName={LABEL}
        icon={<GlobeIcon />}
        name="region"
        title={"Region"}
        options={REGIONS}
      />
    </FieldGroup>
  )

  const removeFolder = (path: string) =>
    form.setFields({ folders: form.fields.folders.filter(folder => folder !== path) })

  const folders = (
    <div className="animate-in fade-in slide-in-from-right-4 flex min-w-0 flex-col gap-4 duration-200">
      <FolderManager
        onSelectFolder={path => form.setFields({ folders: unique([...form.fields.folders, path]) })}
        onRemoveFolder={removeFolder}
        selectedFolders={form.fields.folders}
      />
      <div>
        {form.fields.folders.length === 0 ? (
          <p className="text-muted-foreground flex min-h-10 items-center text-sm">No folders added yet</p>
        ) : (
          <ul aria-label="Added folders" className="flex flex-col gap-1.5">
            {form.fields.folders.map(folder => (
              <li key={folder} className="bg-card flex min-h-10 items-center gap-2 rounded-xl py-1 pr-1 pl-4 text-sm">
                <FolderIcon className="size-4 shrink-0" aria-hidden />
                <span className="no-scrollbar min-w-0 grow overflow-x-auto whitespace-nowrap">{folder}</span>
                <Button
                  variant="ghost"
                  size="icon-sm"
                  className="shrink-0"
                  aria-label={`Remove folder ${folder}`}
                  onPress={() => removeFolder(folder)}
                >
                  <XIcon />
                </Button>
              </li>
            ))}
          </ul>
        )}
        <InputError errors={form.errors["folders"]} show={form.touched.folders} className="justify-start" />
      </div>
    </div>
  )

  return (
    <Form
      form={form}
      onSubmit={onSubmit}
      onSubmitError={errors => {
        const onlyFolders = Object.keys(errors).every(field => field === "folders")
        // Missing folders are no mistake before the user got to pick them
        if (onlyFolders && !isFolderStep) form.setTouched({ folders: false })
        setIsFolderStep(onlyFolders)
      }}
    >
      <EditBody
        title={original ? "Edit Library" : "Create new Library"}
        description={isFolderStep ? "Pick the folders with your audiobooks." : undefined}
        footer={
          <>
            {isFolderStep ? (
              <Button variant="outline" onPress={() => setIsFolderStep(false)}>
                <ArrowLeftIcon /> Back
              </Button>
            ) : (
              !inPage && <DialogClose>Cancel</DialogClose>
            )}
            <Button type="submit" isDisabled={createLibrary.isPending || updateLibrary.isPending}>
              {!isFolderStep ? "Next" : original ? "Save" : "Create library"}
            </Button>
          </>
        }
      >
        {/* Stays mounted, because the lists remember where unticked scanners were dragged to */}
        <div hidden={isFolderStep}>{settings}</div>
        {isFolderStep && folders}
      </EditBody>
    </Form>
  )
}
