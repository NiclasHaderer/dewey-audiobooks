import { RefreshCwIcon, LockIcon, ServerIcon, UserIcon, WifiIcon } from "lucide-react"
import { FC, useEffect, useRef, useState } from "react"
import { toast } from "sonner"
import { Redirect, useSearch } from "wouter"
import { useSession } from "@dewey/client"
import { useLocalNetworkAccess } from "@dewey/client/local-network"
import { invalidate } from "@dewey/client/query-client"
import { parseServerAddress, serverOrigin } from "@dewey/client/server"
import { Logo } from "@dewey/components/icons/logo"
import { FieldGroup, WIDE_LABEL } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { usePasswordToggle } from "@dewey/components/input/password-toggle"
import { Link } from "@dewey/components/link.tsx"
import { Button } from "@dewey/components/ui/button"
import { Form, useForm } from "@dewey/hooks/use-form"
import { useTouch } from "@dewey/hooks/use-media-query"
import { href } from "@dewey/hrefs"
import { queries } from "@dewey/queries/query-definitions"
import { useRegistration } from "@dewey/queries/user-queries"
import { runtime } from "@dewey/runtime"
import { login, register } from "@dewey/state/user-data"

export const LoginRegister: FC<{ type: "register" | "login"; redirectPath?: string }> = ({ type, redirectPath }) => {
  const isRegister = type === "register"
  const loggedIn = useSession(s => s.loggedIn)
  const search = useSearch()
  const isTouch = useTouch()
  // The app asks for the server on this very page, so there is nothing to check yet
  const { data: registration } = useRegistration(!runtime.asksForServer && !loggedIn)

  const passwordRef = useRef("")
  const form = useForm(
    {
      server: serverOrigin(),
      username: "",
      password: "",
      confirmPassword: "",
    },
    {
      keepWhitespace: ["password", "confirmPassword"],
      validate: {
        server: value => {
          if (!runtime.asksForServer) return true
          if (value.length === 0) return "Server address is required"
          return parseServerAddress(value) !== undefined || "Not a valid address"
        },
        username: value => value.length > 0 || "Username is required",
        password: value => {
          if (value.length === 0) return "Password is required"
          if (isRegister && value.length < 6) return "Password must be at least 6 characters long"
          return true
        },
        confirmPassword: value => {
          if (!isRegister) return true
          if (value.length === 0) return "Please confirm your password"
          return value === passwordRef.current || "Passwords do not match"
        },
      },
    }
  )
  useEffect(() => {
    passwordRef.current = form.fields.password
  }, [form.fields.password])

  const password = usePasswordToggle()
  const localNetwork = useLocalNetworkAccess()
  const [submitting, setSubmitting] = useState(false)

  const loginOrRegister = async ({
    confirmPassword: _confirmPassword,
    server,
    ...credentials
  }: (typeof form)["fields"]) => {
    setSubmitting(true)
    try {
      await (isRegister ? register : login)(runtime.asksForServer ? parseServerAddress(server)! : "", credentials)
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "Something went wrong")
      // Registering is refused once someone else is the first user, and then this page has to lead to the login
      void invalidate([queries.registration.queryKey])
    } finally {
      setSubmitting(false)
    }
  }

  if (loggedIn) return <Redirect to={redirectPath || href("/")} replace />

  const otherPage = `${href(isRegister ? "/login/:redirectPath?" : "/register/:redirectPath?", { redirectPath })}?${search}`
  if (registration && (isRegister ? !registration.open : registration.firstUser))
    return <Redirect to={otherPage} replace />
  const offersOtherPage = isRegister ? !registration?.firstUser : (registration?.open ?? runtime.asksForServer)

  return (
    <div className="flex w-full grow flex-col items-center justify-center gap-4 px-5 py-6">
      <div className="relative flex w-full md:max-w-sm">
        <h1 className="mb-4 font-serif text-3xl font-extrabold">{isRegister ? "Register" : "Login"}</h1>
        <div>
          <Logo className="absolute right-0 bottom-0 h-auto w-1/6" />
        </div>
      </div>
      <Form form={form} onSubmit={loginOrRegister}>
        <div className="md:bg-card flex w-full flex-col gap-3 md:max-w-sm md:rounded-xl md:p-6">
          <FieldGroup>
            {runtime.asksForServer ? (
              <ManagedInput
                name="server"
                label="Server"
                labelClassName={WIDE_LABEL}
                placeholder="http://192.168.1.10:8080"
                leftIcon={<ServerIcon />}
                inputMode="url"
                autoComplete="url"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
              />
            ) : null}
            {localNetwork.granted ? null : (
              <Button type="button" variant="outline" onPress={localNetwork.request}>
                <WifiIcon />
                Allow access to the local network
              </Button>
            )}
            <ManagedInput
              name="username"
              label="Username"
              labelClassName={WIDE_LABEL}
              placeholder={isRegister ? "Choose a username" : undefined}
              leftIcon={<UserIcon />}
              autoComplete="username"
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              autoFocus={!isTouch}
            />
            <ManagedInput
              name="password"
              label="Password"
              labelClassName={WIDE_LABEL}
              type={password.type}
              placeholder={isRegister ? "At least 6 characters" : undefined}
              leftIcon={<LockIcon />}
              autoComplete={isRegister ? "new-password" : "current-password"}
              rightIcon={password.toggle}
            />
            {isRegister ? (
              <ManagedInput
                name="confirmPassword"
                label="Confirm password"
                labelClassName={WIDE_LABEL}
                type={password.type}
                placeholder="Re-enter your password"
                leftIcon={<LockIcon />}
                autoComplete="new-password"
                rightIcon={password.toggle}
              />
            ) : null}
          </FieldGroup>
          <Button type="submit" size="lg" isDisabled={submitting} className="w-full disabled:opacity-60">
            {submitting ? <RefreshCwIcon className="animate-spin" /> : isRegister ? "Register" : "Login"}
          </Button>
          {offersOtherPage ? (
            <p className="text-muted-foreground text-center text-sm">
              {isRegister ? "Already have an account?" : "Don't have an account?"}{" "}
              <Link
                href={otherPage}
                className="text-foreground focus-visible:ring-primary/60 rounded font-medium underline focus-visible:ring-2 focus-visible:outline-none"
              >
                {isRegister ? "Login" : "Register"}
              </Link>
            </p>
          ) : null}
        </div>
      </Form>
    </div>
  )
}
