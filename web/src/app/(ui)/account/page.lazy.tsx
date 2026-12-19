import { Redirect } from "wouter"
import { href } from "@dewey/hrefs"

export const AccountOutlet = () => {
  return <Redirect to={href("/settings/account")} />
}
