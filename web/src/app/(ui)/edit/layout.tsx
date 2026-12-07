import { FC, ReactNode } from "react"
import { SectionFrame, SectionMain } from "@dewey/components/settings/settings-section"

export const EditLayout: FC<{ children: ReactNode }> = ({ children }) => (
  <SectionFrame>
    <SectionMain>{children}</SectionMain>
  </SectionFrame>
)
