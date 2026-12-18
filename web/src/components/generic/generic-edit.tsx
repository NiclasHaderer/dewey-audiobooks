/* eslint-disable @typescript-eslint/no-explicit-any */
import { cn } from "cn"
import { FC, ReactNode, useState } from "react"
import { Key } from "react-aria-components"
import { DialogProps } from "@dewey/components/dialogs"
import { EditBody, EditDialog, useEditDone, useEditInPage } from "@dewey/components/settings/settings-edit"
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
  const inPage = useEditInPage()
  const [selectedTab, setSelectedTab] = useState<Key>("information")
  const [submitting, setSubmitting] = useState(false)
  const tabs = [
    { id: "information", label: "Information", content: information(form) },
    ...extraTabs.map(tab => ({ ...tab, content: tab.content(form) })),
    { id: "lookup", label: "Find match", content: search(form, () => setSelectedTab("information")) },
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
          {/* A dialog keeps the Information tab's height for every tab so switching does not resize it, while a
              page scrolls its body and lets each tab take its own height. Not [inert]: react-aria clears that
              attribute on every element around a combobox popover when it closes. [data-inert] is the selector
              it documents. */}
          <div
            className={cn(
              "mt-2 mb-4",
              inPage
                ? "[&>[data-inert]]:hidden"
                : "relative [&>[data-inert]]:invisible [&>[data-inert]_*]:transition-none"
            )}
          >
            {tabs.map(tab => (
              <TabsContent
                key={tab.id}
                id={tab.id}
                shouldForceMount
                className={tab.id === "information" ? undefined : cn("flex flex-col", !inPage && "absolute inset-0")}
              >
                {tab.content}
              </TabsContent>
            ))}
          </div>
        </Tabs>
      </EditBody>
    </Form>
  )
}
