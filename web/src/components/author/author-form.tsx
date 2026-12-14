import { toBase64 } from "@/utils/utils.ts"
import { LinkIcon, MapPinIcon, PartyPopperIcon, SkullIcon, UserIcon, UploadIcon } from "lucide-react"
import { FC, useRef } from "react"
import { AuthorUpdate } from "@dewey/client"
import { CoverPlaceholder } from "@dewey/components/generic/cover-placeholder"
import { FieldGroup } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { ResponsiveImage } from "@dewey/components/responsive-image"
import { useCoverSrc } from "@dewey/downloads"
import { FormContext } from "../../hooks/use-form"
import { HtmlEditor } from "../html-editor"

export const AuthorForm: FC<{ form: FormContext<AuthorUpdate> }> = ({ form }) => {
  const imageInputRef = useRef<HTMLInputElement>(null)
  const cover = useCoverSrc()
  return (
    <>
      <div className="flex flex-col pb-2 md:flex-row">
        <div className="flex cursor-pointer items-center justify-center pr-2">
          <div className="group relative flex flex-col justify-center">
            {form.fields.image ? (
              <ResponsiveImage
                className="mx-2 mt-2 h-52 min-h-52 w-52 cursor-pointer rounded-full bg-cover"
                src={cover(form.fields.image) ?? ""}
                alt="author"
                onClick={() => imageInputRef.current && imageInputRef.current.click()}
              />
            ) : (
              <button
                type="button"
                aria-label="Upload image"
                className="m-2 cursor-pointer"
                onClick={() => imageInputRef.current && imageInputRef.current.click()}
              >
                <CoverPlaceholder kind="person" className="size-52 rounded-full" />
              </button>
            )}
            <input
              className="hidden"
              ref={imageInputRef}
              type="file"
              accept="image/*"
              onChange={async () => {
                const file = imageInputRef.current!.files![0]
                const base64 = await toBase64(file)
                form.setFields({ image: base64 })
              }}
            />
            <div className="bg-card absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 rounded-full p-2 opacity-0 transition-all group-hover:opacity-70">
              <UploadIcon className="h-6 w-6" />
            </div>
          </div>
        </div>
        <div>
          <FieldGroup className="max-md:mt-4">
            <ManagedInput wrapperClassName="md:pt-2" name="name" label="Name" leftIcon={<UserIcon />} />
            <ManagedInput
              wrapperClassName="md:pt-2"
              name="birthDate"
              type="date"
              label="Born"
              leftIcon={<PartyPopperIcon />}
            />
            <ManagedInput
              wrapperClassName="md:pt-2"
              name="deathDate"
              type="date"
              label="Died"
              leftIcon={<SkullIcon />}
            />
            <ManagedInput wrapperClassName="md:pt-2" name="bornIn" label="Born in" leftIcon={<MapPinIcon />} />
            <ManagedInput wrapperClassName="md:pt-2" name="website" label="Website" leftIcon={<LinkIcon />} />
          </FieldGroup>
        </div>
      </div>
      <HtmlEditor
        className="grow"
        placeholder="Biography"
        value={form.fields.biography}
        onChange={biography => form.setFields({ biography })}
      />
    </>
  )
}
