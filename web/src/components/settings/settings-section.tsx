import { cn } from "cn"
import { ArrowLeftIcon } from "lucide-react"
import { createContext, FC, ReactNode, useCallback, useContext } from "react"
import { useLocation } from "wouter"
import { DeweyUserWithPermissions, UserPermissions } from "@dewey/client"
import { Link } from "@dewey/components/link"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { href } from "@dewey/hrefs"

export const SettingsUserContext = createContext<DeweyUserWithPermissions<UserPermissions> | null>(null)

export const useSettingsUser = () => {
  const user = useContext(SettingsUserContext)
  if (!user) throw new Error("useSettingsUser must be used inside the SettingsLayout")
  return user
}

export const SectionLayout: FC<{ aside?: ReactNode; children: ReactNode }> = ({ aside, children }) => (
  <div className="flex min-h-0 grow overflow-hidden max-md:-mb-(--bottom-height)">
    {aside}
    <main className="flex min-w-0 grow flex-col overflow-y-auto p-4 pb-4 max-md:pt-0 max-md:pb-[calc(var(--bottom-height)+(--spacing(4)))] sm:p-8 md:pb-8">
      {children}
    </main>
  </div>
)

/**
 * Going back in history, instead of pushing `fallback`, keeps the system back gesture from returning to the page just
 * left. A page with no app entry before it, such as one opened from a link, would leave the app, so it replaces itself
 * with `fallback`.
 */
export const useBack = (fallback: string) => {
  const [, navigate] = useLocation()
  return useCallback(() => {
    if ("navigation" in window && navigation.canGoBack) history.back()
    else navigate(fallback, { replace: true })
  }, [fallback, navigate])
}

const BackLink: FC<{ back: string; className: string }> = ({ back, className }) => {
  const goBack = useBack(back)
  return (
    <Link
      href={back}
      aria-label="Back"
      className={className}
      onClick={event => {
        event.preventDefault()
        goBack()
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
}> = ({ title, back, description, children }) => {
  usePageTitle(title)
  return (
    <>
      <header className="bg-background/75 touch:bg-background no-touch:backdrop-blur-xl sticky top-0 z-10 -mx-4 mb-4 flex h-14 shrink-0 items-center gap-2 px-2 sm:-mx-8 sm:mb-8 sm:px-6 md:hidden">
        {back ? (
          <BackLink back={back} className="rounded-md p-2" />
        ) : (
          <Link href={href("/you")} aria-label="Back to all settings" className="rounded-md p-2">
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
}
