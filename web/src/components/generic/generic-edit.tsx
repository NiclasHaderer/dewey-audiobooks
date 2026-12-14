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
  extraTabs = [],
  search,
}: {
  title: string
  initial: T
  options?: FormOptions<T>
  onSubmit: (changes: Partial<T>) => Promise<unknown>
  information: (form: FormContext<T>) => ReactNode
  extraTabs?: { id: string; label: string; content: (form: FormContext<T>) => ReactNode }[]
  search: (form: FormContext<T>, onSelect: () => void) => ReactNode
}) {
  const form = useForm(initial, options)
  const done = useEditDone()
  const [selectedTab, setSelectedTab] = useState<Key>("information")
  const [submitting, setSubmitting] = useState(false)
  const tabs = [
    { id: "information", label: "Information", content: information(form), className: undefined },
    ...extraTabs.map(tab => ({ ...tab, content: tab.content(form), className: undefined })),
    {
      id: "lookup",
      label: "Find match",
      content: search(form, () => setSelectedTab("information")),
      className: "flex flex-col",
    },
  ]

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
            {tabs.map(tab => (
              <TabsTrigger key={tab.id} id={tab.id} className="flex-1">
                {tab.label}
              </TabsTrigger>
            ))}
          </TabsList>
          <div className="mt-2 grid [&>*]:col-start-1 [&>*]:row-start-1 [&>[inert]]:invisible [&>[inert]_*]:transition-none">
            {tabs.map(tab => (
              <TabsContent key={tab.id} id={tab.id} shouldForceMount className={tab.className}>
                {tab.content}
              </TabsContent>
            ))}
          </div>
        </Tabs>
      </EditBody>
    </Form>
  )
}
