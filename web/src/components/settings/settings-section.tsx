import { cn } from "cn"
import { FC, ReactNode } from "react"

// On a phone the settings header already names the section
export const SettingsSection: FC<{ title: string; description?: ReactNode; children: ReactNode }> = ({
  title,
  description,
  children,
}) => (
  <>
    <h2 className={cn("text-xl max-md:hidden", description ? "mb-1" : "mb-4")}>{title}</h2>
    {description ? <p className="text-muted-foreground mb-6 text-sm">{description}</p> : null}
    {children}
  </>
)
