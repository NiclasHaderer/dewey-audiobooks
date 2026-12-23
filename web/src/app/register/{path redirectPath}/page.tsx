import { FC } from "react"
import { LoginRegister } from "@dewey/components/login-register.tsx"

export const RegisterOutlet: FC<{ redirectPath?: string }> = ({ redirectPath }) => (
  <LoginRegister type="register" redirectPath={redirectPath} />
)
