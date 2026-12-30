import { createContext, useContext, useEffect } from "react"
import { APP_NAME } from "@dewey/const"

export const showTitle = (title: string | undefined) => {
  document.title = title ? `${title} - ${APP_NAME}` : APP_NAME
  return () => {
    document.title = APP_NAME
  }
}

type ShowTitle = (title: string | undefined) => (() => void) | void

// A page that stays mounted while another one is on screen passes its title to the pager instead of the document.
export const PageTitleContext = createContext<ShowTitle>(showTitle)

export const usePageTitle = (title: string | undefined) => {
  const show = useContext(PageTitleContext)
  useEffect(() => show(title), [title, show])
}
