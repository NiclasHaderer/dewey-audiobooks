import { toBase64 } from "@/utils/utils.ts"
import { LinkIcon, MapPinIcon, PartyPopperIcon, SkullIcon, UserIcon, UploadIcon } from "lucide-react"
import { FC, useRef } from "react"
import { AuthorUpdate } from "@dewey/client"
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
              <UserIcon
                className="m-2 h-52 w-52 cursor-pointer rounded-full"
                onClick={() => imageInputRef.current && imageInputRef.current.click()}
              />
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
            <ManagedInput
              wrapperClassName="pt-2"
              name="name"
              labelClassName="w-28"
              label="Name"
              leftIcon={<UserIcon />}
            />
            <ManagedInput
              wrapperClassName="pt-2"
              name="birthDate"
              type="date"
              labelClassName="w-28"
              label="Born"
              leftIcon={<PartyPopperIcon />}
            />
            <ManagedInput
              wrapperClassName="pt-2"
              name="deathDate"
              type="date"
              labelClassName="w-28"
              label="Died"
              leftIcon={<SkullIcon />}
            />
            <ManagedInput
              wrapperClassName="pt-2"
              name="bornIn"
              labelClassName="w-28"
              label="Born in"
              leftIcon={<MapPinIcon />}
            />
            <ManagedInput
              wrapperClassName="pt-2"
              name="website"
              labelClassName="w-28"
              label="Website"
              leftIcon={<LinkIcon />}
            />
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
