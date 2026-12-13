import { useEffect } from "react"

const APP_TITLE = document.title

export const usePageTitle = (title: string | undefined) => {
  useEffect(() => {
    document.title = title ? `${title} - ${APP_TITLE}` : APP_TITLE
    return () => {
      document.title = APP_TITLE
    }
  }, [title])
}
