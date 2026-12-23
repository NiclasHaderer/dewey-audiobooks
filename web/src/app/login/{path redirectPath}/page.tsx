import { FC } from "react"
import { LoginRegister } from "@dewey/components/login-register.tsx"

export const LoginOutlet: FC<{ redirectPath?: string }> = ({ redirectPath }) => (
  <LoginRegister type="login" redirectPath={redirectPath} />
)
