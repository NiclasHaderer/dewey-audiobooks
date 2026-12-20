import { useEffect } from "react"
import { APP_NAME } from "@dewey/const"

export const usePageTitle = (title: string | undefined) => {
  useEffect(() => {
    document.title = title ? `${title} - ${APP_NAME}` : APP_NAME
    return () => {
      document.title = APP_NAME
    }
  }, [title])
}
