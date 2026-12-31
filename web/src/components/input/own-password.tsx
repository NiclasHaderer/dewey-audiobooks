import { LockIcon } from "lucide-react"
import { FC } from "react"
import { WIDE_LABEL } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { usePasswordToggle } from "@dewey/components/input/password-toggle"

export const requirePassword = (password: string) => password.length > 0 || "Password is required"

/** Asks for the password of the logged-in user, which confirms that it is really them. */
export const OwnPassword: FC<{ name: string; labelClassName?: string }> = ({ name, labelClassName = WIDE_LABEL }) => {
  const password = usePasswordToggle()
  return (
    <ManagedInput
      name={name}
      label="Your password"
      labelClassName={labelClassName}
      type={password.type}
      autoComplete="current-password"
      placeholder="Password"
      leftIcon={<LockIcon />}
      rightIcon={password.toggle}
    />
  )
}
