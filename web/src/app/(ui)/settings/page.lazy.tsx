import { Redirect } from "wouter"
import { appItem } from "@dewey/components/menu/settings-nav"

export const SettingsOutlet = () => <Redirect to={appItem.href} replace />
