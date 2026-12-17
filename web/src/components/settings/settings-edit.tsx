import { cn } from "cn"
import { ChevronRightIcon, LucideIcon } from "lucide-react"
import { createContext, FC, ReactNode, useCallback, useContext } from "react"
import { Button as RowButton } from "react-aria-components"
import { useLocation } from "wouter"
import { DialogLoader, openDialog } from "@dewey/components/dialogs"
import { useOnlineOnly } from "@dewey/components/generic/online-only"
import { SettingsSection, useBack } from "@dewey/components/settings/settings-section"
import { Button } from "@dewey/components/ui/button"
import {
  Dialog,
  DialogClose,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@dewey/components/ui/dialog"
import { useDialog } from "@dewey/hooks/use-dialog"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { rowInteraction } from "@dewey/lib/interaction-styles"

/** Where an edit form is shown: a dialog has no `back`, a page leaves towards it. */
type Frame = { done: () => void; back?: string }

const FrameContext = createContext<Frame | null>(null)

const useFrame = () => {
  const frame = useContext(FrameContext)
  if (!frame) throw new Error("Edit forms must be rendered inside an EditDialog or an EditPage")
  return frame
}

export const useEditDone = () => useFrame().done

export const useEditInPage = () => useFrame().back !== undefined

export const EditBody: FC<{
  title: string
  description?: ReactNode
  submit?: { label?: string; isPending: boolean }
  children: ReactNode
}> = ({ title, description, submit, children }) => {
  const { back, done } = useFrame()
  const actionClass = back ? "w-full sm:w-auto sm:self-end" : undefined
  const action = submit ? (
    <Button type="submit" isDisabled={submit.isPending} className={actionClass}>
      {submit.label ?? "Save"}
    </Button>
  ) : (
    <Button onPress={done} className={actionClass}>
      Done
    </Button>
  )

  if (!back)
    return (
      <>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        <div className="min-w-0">
          {description && <DialogDescription className="mb-4">{description}</DialogDescription>}
          {children}
          <DialogFooter>
            {submit && <DialogClose>Cancel</DialogClose>}
            {action}
          </DialogFooter>
        </div>
      </>
    )

  return (
    <SettingsSection title={title} back={back} description={description}>
      <div className="mx-auto flex w-full max-w-3xl grow flex-col">
        {children}
        <div className="mt-auto flex flex-col max-md:pt-6">{action}</div>
      </div>
    </SettingsSection>
  )
}

export const EditDialog: FC<{
  isOpen?: boolean
  onClose: () => void
  className?: string
  children: ReactNode
}> = ({ isOpen = true, onClose, className, children }) => (
  <Dialog
    isOpen={isOpen}
    onOpenChange={open => !open && onClose()}
    className={cn("max-h-[calc(100dvh-2rem)] overflow-y-auto sm:max-w-lg", className)}
  >
    <FrameContext.Provider value={{ done: onClose }}>{children}</FrameContext.Provider>
  </Dialog>
)

export const EditPage: FC<{ back: string; children: ReactNode }> = ({ back, children }) => {
  const goBack = useBack(back)
  return <FrameContext.Provider value={{ back, done: goBack }}>{children}</FrameContext.Provider>
}

/** Edits an item in a dialog on desktop and on its own page on phones. `href` must be stable. */
export const useEdit = <T,>(href: (item: T) => string) => {
  const isDesktop = useBreakpoint("md")
  const [, navigate] = useLocation()
  const { open: show, ...dialog } = useDialog<T>()
  const open = useCallback(
    (next: T) => (isDesktop ? show(next) : navigate(href(next))),
    [isDesktop, navigate, href, show]
  )
  return { ...dialog, open }
}

export const useEditOpener = () => {
  const isDesktop = useBreakpoint("md")
  const [, navigate] = useLocation()
  return <P extends object>(href: string, load: DialogLoader<P>, props: P) =>
    isDesktop ? openDialog(load, props) : navigate(href)
}

export const SettingsGroup: FC<{ title: string; children: ReactNode }> = ({ title, children }) => (
  <section className="flex flex-col gap-1 max-md:gap-2">
    <h3 className="text-muted-foreground text-xs font-medium tracking-wide uppercase max-md:px-4">{title}</h3>
    <ul className="divide-border max-md:bg-card divide-y max-md:overflow-hidden max-md:rounded-xl">{children}</ul>
  </section>
)

export const settingsRowPadding = "max-md:px-4"

const rowClass = cn(
  rowInteraction,
  "-mx-2 flex h-14 w-[calc(100%+(--spacing(4)))] items-center gap-3 px-2 max-md:mx-0 max-md:w-full max-md:rounded-none",
  settingsRowPadding
)

const identity = (href: string) => href

export const EditRow: FC<{ label: string; href: string; Icon: LucideIcon; value: string; children: ReactNode }> = ({
  label,
  href,
  Icon,
  value,
  children,
}) => {
  const edit = useEdit(identity)
  const open = useOnlineOnly(() => edit.open(href))
  return (
    <li>
      <RowButton onPress={open.run} className={cn(rowClass, open.offlineClass)}>
        <Icon aria-hidden className="text-muted-foreground size-5 shrink-0" />
        <span className="grow text-left text-sm font-medium">{label}</span>
        <span className="text-muted-foreground min-w-0 truncate text-sm">{value}</span>
        <ChevronRightIcon aria-hidden className="text-muted-foreground size-4 shrink-0" />
      </RowButton>
      {edit.item && (
        <EditDialog key={edit.key} isOpen={edit.isOpen} onClose={edit.close}>
          {children}
        </EditDialog>
      )}
    </li>
  )
}
