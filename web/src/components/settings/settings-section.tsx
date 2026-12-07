import { cn } from "cn"
import { ArrowLeftIcon } from "lucide-react"
import { FC, ReactNode, useCallback } from "react"
import { useLocation } from "wouter"
import { Link } from "@dewey/components/link"

export const SectionFrame: FC<{ children: ReactNode }> = ({ children }) => (
  <div className="flex min-h-0 grow overflow-hidden max-md:-mb-(--bottom-height)">{children}</div>
)

export const SectionMain: FC<{ children: ReactNode }> = ({ children }) => (
  <main className="flex min-w-0 grow flex-col overflow-y-auto p-4 pb-4 max-md:pt-0 max-md:pb-[calc(var(--bottom-height)+--spacing(4))] sm:p-8 md:pb-8">
    {children}
  </main>
)

/** History state for navigating to a page that leaves with `useLeave`. */
export const OPENED_IN_APP = { openedInApp: true }

/**
 * Leaves a page the way the user came. Going back in history, instead of pushing `fallback`, keeps the system back
 * gesture from returning to the page just left and returns to wherever the page was opened from. A page loaded
 * directly has no app entry before it, so it replaces itself with `fallback`.
 */
export const useLeave = (fallback: string) => {
  const [, navigate] = useLocation()
  return useCallback(() => {
    if ((history.state as Partial<typeof OPENED_IN_APP> | null)?.openedInApp) history.back()
    else navigate(fallback, { replace: true })
  }, [fallback, navigate])
}

const BackLink: FC<{ back: string; className: string }> = ({ back, className }) => {
  const leave = useLeave(back)
  return (
    <Link
      href={back}
      aria-label="Back"
      className={className}
      onClick={event => {
        event.preventDefault()
        leave()
      }}
    >
      <ArrowLeftIcon className="size-5" />
    </Link>
  )
}

export const SettingsSection: FC<{
  title: string
  back?: string | undefined
  description?: ReactNode
  children: ReactNode
}> = ({ title, back, description, children }) => (
  <>
    <header className="bg-background/75 sticky top-0 z-10 -mx-4 mb-4 flex h-14 shrink-0 items-center gap-2 px-2 backdrop-blur-xl sm:-mx-8 sm:mb-8 sm:px-6 md:hidden">
      {back ? (
        <BackLink back={back} className="rounded-md p-2" />
      ) : (
        <Link href="/you" aria-label="Back to all settings" className="rounded-md p-2">
          <ArrowLeftIcon className="size-5" />
        </Link>
      )}
      <h1 className="truncate text-lg font-medium">{title}</h1>
    </header>
    <div className={cn("flex items-center gap-2 max-md:hidden", description ? "mb-1" : "mb-4")}>
      {back && <BackLink back={back} className="-ml-2 rounded-md p-1" />}
      <h2 className="text-xl">{title}</h2>
    </div>
    {description ? <p className="text-muted-foreground mb-6 text-sm">{description}</p> : null}
    {children}
  </>
)
