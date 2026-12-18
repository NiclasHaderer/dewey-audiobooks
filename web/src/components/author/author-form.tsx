import { LinkIcon, MapPinIcon, PartyPopperIcon, SkullIcon, UserIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { AuthorUpdate } from "@dewey/client"
import { FieldGroup } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { FormContext } from "../../hooks/use-form"
import { HtmlEditor } from "../html-editor"

export const AuthorForm: FC<{ form: FormContext<AuthorUpdate>; cover: ReactNode }> = ({ form, cover }) => {
  return (
    <>
      <div className="flex flex-col pb-2 md:flex-row">
        <div className="mx-2 mt-2">{cover}</div>
        <div className="min-w-0 grow">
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
