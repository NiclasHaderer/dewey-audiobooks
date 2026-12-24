import { ComponentProps, createContext, ElementType, ReactNode, useContext, useState } from "react"

const CONTEXT = createContext<HTMLElement | null>(null)

type ScrollSurfaceProps<T extends ElementType> = { as?: T; children?: ReactNode } & Omit<
  ComponentProps<T>,
  "as" | "children" | "ref"
>

export function ScrollSurface<T extends ElementType = "div">({ as, children, ...props }: ScrollSurfaceProps<T>) {
  const Element = as ?? "div"
  const [surface, setSurface] = useState<HTMLElement | null>(null)

  return (
    <Element ref={setSurface} {...props}>
      <CONTEXT.Provider value={surface}>{children}</CONTEXT.Provider>
    </Element>
  )
}

export const useScrollSurface = () => useContext(CONTEXT)
