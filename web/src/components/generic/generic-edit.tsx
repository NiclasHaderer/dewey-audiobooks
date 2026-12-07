/* eslint-disable @typescript-eslint/no-explicit-any */
import { FC, ReactNode, useState } from "react"
import { Key } from "react-aria-components"
import { DialogProps } from "@dewey/components/dialogs"
import { EditBody, EditDialog, useEditDone } from "@dewey/components/settings/settings-edit"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@dewey/components/ui/tabs"
import { Form, FormContext, FormOptions, useForm } from "@dewey/hooks/use-form.tsx"

export const genericEditDialog =
  <P extends object>(Edit: FC<P>): FC<P & DialogProps> =>
  ({ isOpen, onOpenChange, ...props }) => (
    <EditDialog isOpen={isOpen} onClose={() => onOpenChange(false)} className="sm:max-w-[85%] lg:max-w-4xl">
      <Edit {...(props as P)} />
    </EditDialog>
  )

export function GenericEdit<T extends Record<string, any>>({
  title,
  initial,
  options,
  onSubmit,
  information,
  search,
}: {
  title: string
  initial: T
  options?: FormOptions<T>
  onSubmit: (changes: Partial<T>) => Promise<unknown>
  information: (form: FormContext<T>) => ReactNode
  search: (form: FormContext<T>, onSelect: () => void) => ReactNode
}) {
  const form = useForm(initial, options)
  const done = useEditDone()
  const [selectedTab, setSelectedTab] = useState<Key>("information")
  const [submitting, setSubmitting] = useState(false)

  return (
    <Form
      form={form}
      onSubmit={async () => {
        setSubmitting(true)
        try {
          await onSubmit(form.changedFields())
          done()
        } finally {
          setSubmitting(false)
        }
      }}
    >
      <EditBody title={title} submit={{ isPending: submitting }}>
        <Tabs selectedKey={selectedTab} onSelectionChange={setSelectedTab}>
          <TabsList className="w-full">
            <TabsTrigger id="information" className="w-1/2">
              Information
            </TabsTrigger>
            <TabsTrigger id="lookup" className="w-1/2">
              Find match
            </TabsTrigger>
          </TabsList>
          <div className="mt-2 grid [&>*]:col-start-1 [&>*]:row-start-1 [&>[inert]]:invisible [&>[inert]_*]:transition-none">
            <TabsContent id="information" shouldForceMount>
              {information(form)}
            </TabsContent>
            <TabsContent id="lookup" shouldForceMount className="flex flex-col">
              {search(form, () => setSelectedTab("information"))}
            </TabsContent>
          </div>
        </Tabs>
      </EditBody>
    </Form>
  )
}
