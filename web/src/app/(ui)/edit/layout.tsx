import { FC, ReactNode } from "react"
import { SectionLayout } from "@dewey/components/settings/settings-section"

export const EditLayout: FC<{ children: ReactNode }> = ({ children }) => <SectionLayout>{children}</SectionLayout>
