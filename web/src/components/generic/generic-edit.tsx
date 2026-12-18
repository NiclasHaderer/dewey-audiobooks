/* eslint-disable @typescript-eslint/no-explicit-any */
import { cn } from "cn"
import { ArrowLeftIcon, SearchIcon, WandSparklesIcon } from "lucide-react"
import { FC, Fragment, ReactNode, useState } from "react"
import { Key } from "react-aria-components"
import { MetadataAgentID } from "@dewey/client"
import { DialogProps } from "@dewey/components/dialogs"
import { PlaceholderKind } from "@dewey/components/generic/cover-placeholder"
import {
  changedFields,
  isEmpty,
  MatchFormat,
  MatchReview,
  matchKey,
  SelectedMatch,
} from "@dewey/components/generic/match-review"
import { CoverCandidate, CoverCandidates, CoverPreview, CoverThumb } from "@dewey/components/input/cover-picker"
import { EditBody, EditDialog, useEditDone, useEditInPage } from "@dewey/components/settings/settings-edit"
import { Button } from "@dewey/components/ui/button"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@dewey/components/ui/tabs"
import { Form, FormContext, FormOptions, useForm } from "@dewey/hooks/use-form.tsx"

export const genericEditDialog =
  <P extends object>(Edit: FC<P>): FC<P & DialogProps> =>
  ({ isOpen, onOpenChange, ...props }) => (
    <EditDialog isOpen={isOpen} onClose={() => onOpenChange(false)} className="sm:max-w-[85%] lg:max-w-4xl">
      <Edit {...(props as P)} />
    </EditDialog>
  )

export type Match<T> = {
  id: MetadataAgentID
  merge: (fields: T) => T
  cover: string | null | undefined
  finish?: (fields: T) => Promise<T>
}

export function GenericEdit<T extends Record<string, any>>({
  title,
  initial,
  options,
  onSubmit,
  details,
  extraTabs = [],
  cover,
  match,
}: {
  title: string
  initial: T
  options?: FormOptions<T>
  onSubmit: (changes: Partial<T>) => Promise<unknown>
  details: (form: FormContext<T>, cover: ReactNode) => ReactNode
  extraTabs?: { id: string; label: string; fields: (keyof T)[]; content: (form: FormContext<T>) => ReactNode }[]
  cover: {
    field: keyof T & string
    kind: PlaceholderKind
    alt: string
    search: (show: (found: CoverCandidate[], loading: boolean) => ReactNode, searchNow: boolean) => ReactNode
  }
  match: {
    labels: Partial<Record<keyof T, string>>
    format?: MatchFormat<T>
    unchecked?: (keyof T)[]
    search: (form: FormContext<T>, onSelect: (match: Match<T> | null) => void) => ReactNode
  }
}) {
  const form = useForm(initial, options)
  const done = useEditDone()
  const inPage = useEditInPage()
  const [selectedTab, setSelectedTab] = useState<Key>("details")
  const [coverSeen, setCoverSeen] = useState(false)
  if (selectedTab === "cover" && !coverSeen) setCoverSeen(true)
  const [submitting, setSubmitting] = useState(false)
  const [added, setAdded] = useState<CoverCandidate[]>([])
  const [pending, setPending] = useState<{
    key: string
    before: T
    after: T
    provided: (keyof T)[]
    changed: (keyof T)[]
    checked: (keyof T)[]
    cover: string | null | undefined
    finish: ((fields: T) => Promise<T>) | undefined
  } | null>(null)
  const [applying, setApplying] = useState(false)
  const [matching, setMatching] = useState(false)
  const withoutMatch = added.filter(candidate => candidate.label !== "Match")

  const reviewLabels = { [cover.field]: "Cover", ...match.labels } as Partial<Record<keyof T, string>>
  const reviewFormat = {
    ...match.format,
    [cover.field]: (src: string) => <CoverThumb kind={cover.kind} value={src} />,
  } as MatchFormat<T>

  const selectMatch = (next: Match<T> | null) => {
    if (next) {
      const before = form.fields
      const blank = next.merge({
        ...before,
        ...Object.fromEntries(Object.keys(match.labels).map(field => [field, null])),
      })
      const provided = [
        ...Object.keys(match.labels).filter(field => !isEmpty(blank[field])),
        ...(next.cover ? [cover.field] : []),
      ]
      const after = { ...next.merge(before), [cover.field]: next.cover || before[cover.field] }
      const changed = changedFields(reviewLabels, before, after)
      const unchecked: (keyof T)[] = [cover.field, ...(match.unchecked ?? [])]
      const checked = changed.filter(field => !unchecked.includes(field))
      setPending({
        key: matchKey(next.id),
        before,
        after,
        provided,
        changed,
        checked,
        cover: next.cover,
        finish: next.finish,
      })
    } else {
      setPending(null)
    }
  }

  const applyMatch = async () => {
    if (!pending) return
    const { before, after, checked, finish } = pending
    const skipped = Object.keys(reviewLabels).filter(field => !checked.includes(field))
    const next = { ...after, ...Object.fromEntries(skipped.map(field => [field, before[field]])) }
    setApplying(true)
    try {
      form.setAllFields(finish ? await finish(next) : next)
    } catch {
      // The query client already shows the failed request, and the review stays open to try again
      return
    } finally {
      setApplying(false)
    }
    setAdded(pending.cover ? [{ cover: pending.cover, label: "Match" }, ...withoutMatch] : withoutMatch)
    setPending(null)
    setMatching(false)
  }
  const current = initial[cover.field] as string | null | undefined
  const value = form.fields[cover.field] as string | null | undefined
  const setCover = (next: string | null) => form.setFields({ [cover.field]: next } as Partial<T>)
  const addCandidate = (candidate: CoverCandidate) =>
    setAdded(previous => [candidate, ...previous.filter(other => other.cover !== candidate.cover)])

  const tabs = [
    {
      id: "details",
      label: "Details",
      content: (
        <div className="grid [&>*]:col-start-1 [&>*]:row-start-1">
          <div className={cn(matching && "invisible [&_*]:transition-none")}>
            {details(
              form,
              <div className="flex w-fit flex-col gap-2 max-md:mx-auto md:pr-2">
                <CoverPreview alt={cover.alt} kind={cover.kind} value={value} onPress={() => setSelectedTab("cover")} />
                <Button variant="outline" size="sm" onPress={() => setMatching(true)}>
                  <SearchIcon /> Find match
                </Button>
              </div>
            )}
          </div>
          {matching ? (
            <div>
              <SelectedMatch.Provider value={pending?.key ?? null}>
                {match.search(form, selectMatch)}
              </SelectedMatch.Provider>
              {pending ? (
                <MatchReview
                  key={pending.key}
                  labels={reviewLabels}
                  before={pending.before}
                  after={pending.after}
                  provided={pending.provided}
                  format={reviewFormat}
                  checked={pending.checked}
                  onCheckedChange={checked => setPending({ ...pending, checked })}
                />
              ) : null}
            </div>
          ) : null}
        </div>
      ),
    },
    {
      id: "cover",
      label: "Cover",
      // Remounted on the first visit so the search starts then and not when the dialog opens
      content: (
        <Fragment key={String(coverSeen)}>
          {cover.search(
            (found, loading) => (
              <CoverCandidates
                kind={cover.kind}
                value={value}
                onChange={setCover}
                loading={loading}
                own={[...(current ? [{ cover: current, label: "Current" }] : []), ...added]}
                found={found}
                onUpload={upload => {
                  addCandidate({ cover: upload, label: "Uploaded" })
                  setCover(upload)
                }}
              />
            ),
            coverSeen
          )}
        </Fragment>
      ),
    },
    ...extraTabs.map(tab => ({ ...tab, content: tab.content(form) })),
  ]

  return (
    <Form
      form={form}
      onSubmitError={errors => {
        const field = (Object.keys(errors) as (keyof T)[]).find(key => errors[key]?.length)
        if (field === undefined) return
        const tab = extraTabs.find(tab => tab.fields.includes(field))?.id ?? "details"
        if (tab === "details") setMatching(false)
        setSelectedTab(tab)
      }}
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
      <EditBody
        title={title}
        submit={{ isPending: submitting }}
        footer={
          matching ? (
            <>
              <Button variant="outline" onPress={() => setMatching(false)}>
                <ArrowLeftIcon /> Back
              </Button>
              {/* Keyed so React does not reuse this element for Save. react-aria fires onPress on pointerup and
                  the footer switches back right away, so the browser's click that follows would land on the
                  submit button. */}
              <Button key="fill-in" isDisabled={!pending?.checked.length || applying} onPress={() => void applyMatch()}>
                <WandSparklesIcon /> Fill in{" "}
                {pending && pending.checked.length !== pending.changed.length ? pending.checked.length : "all"}
              </Button>
            </>
          ) : undefined
        }
      >
        <Tabs selectedKey={selectedTab} onSelectionChange={setSelectedTab} className={cn(!inPage && "min-h-0 flex-1")}>
          <TabsList className="w-full shrink-0">
            {tabs.map(tab => (
              <TabsTrigger key={tab.id} id={tab.id} className="flex-1">
                {tab.label}
              </TabsTrigger>
            ))}
          </TabsList>
          {/* A dialog keeps the Details tab's height for every tab so switching does not resize it, while a
              page scrolls its body and lets each tab take its own height. Not [inert]: react-aria clears that
              attribute on every element around a combobox popover when it closes. [data-inert] is the selector
              it documents. */}
          <div
            className={cn(
              "mt-2 mb-4",
              inPage
                ? "[&>[data-inert]]:hidden"
                : "relative -mx-4 min-h-0 overflow-x-hidden overflow-y-auto px-4 [&>[data-inert]]:invisible [&>[data-inert]_*]:transition-none"
            )}
          >
            {tabs.map(tab => (
              <TabsContent
                key={tab.id}
                id={tab.id}
                shouldForceMount
                className={
                  tab.id === "details" ? undefined : cn("flex flex-col", !inPage && "absolute inset-x-4 inset-y-0")
                }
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
