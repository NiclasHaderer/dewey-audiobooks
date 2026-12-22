import dompurify, { Config } from "dompurify"
import { motion } from "motion/react"
import { CSSProperties, FC, useLayoutEffect, useRef, useState } from "react"
import { Button } from "@dewey/components/ui/button"

// Anyone who can edit a book or tag an audio file writes this HTML, and DOMPurify on its own only stops scripts. With
// styles, forms and images a description could still cover the app with a login form of its own.
const TEXT_ONLY: Config = {
  ALLOWED_TAGS: [
    ...["p", "br", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li", "div", "span"],
    ...["b", "strong", "i", "em", "u", "s", "sub", "sup", "a"],
  ],
  ALLOWED_ATTR: ["href"],
  ALLOW_DATA_ATTR: false,
  ALLOW_ARIA_ATTR: false,
  ALLOWED_URI_REGEXP: /^https?:/i,
}

export const HtmlViewerImpl: FC<{
  content: string | null | undefined
  className?: string | undefined
  collapsedLines?: number
}> = ({ content, className, collapsedLines }) => {
  const contentRef = useRef<HTMLDivElement>(null)
  const [expanded, setExpanded] = useState(false)
  const [clamped, setClamped] = useState(true)
  const [collapsedHeight, setCollapsedHeight] = useState<number>()
  const [overflows, setOverflows] = useState(false)

  useLayoutEffect(() => {
    const element = contentRef.current
    if (!element || collapsedLines === undefined) return
    setCollapsedHeight(element.offsetHeight)
    setOverflows(element.scrollHeight > element.clientHeight + 1)
  }, [content, collapsedLines])

  if (!content) return null

  const clamp: CSSProperties | undefined =
    collapsedLines !== undefined && clamped
      ? { display: "-webkit-box", WebkitBoxOrient: "vertical", WebkitLineClamp: collapsedLines, overflow: "hidden" }
      : undefined

  // The ellipsis only comes back once the box has finished shrinking, otherwise
  // the text snaps to five lines while the container is still collapsing.
  const toggle = () => {
    if (expanded) return setExpanded(false)
    setClamped(false)
    setExpanded(true)
  }

  return (
    <>
      <motion.div
        initial={false}
        animate={{ height: expanded || collapsedHeight === undefined ? "auto" : collapsedHeight }}
        transition={{ duration: 0.25, ease: "easeInOut" }}
        onAnimationComplete={() => !expanded && setClamped(true)}
        onClick={event => {
          if (!overflows || (event.target as HTMLElement).closest("a")) return
          // A selection means the tap was a text drag or long-press to copy, not a toggle.
          if (window.getSelection()?.isCollapsed === false) return
          toggle()
        }}
        className={`overflow-hidden ${overflows ? "cursor-pointer" : ""}`}
      >
        <div
          ref={contentRef}
          style={clamp}
          className={`prose dark:prose-invert max-w-none ${className ?? ""}`}
          dangerouslySetInnerHTML={{ __html: dompurify.sanitize(content ?? "", TEXT_ONLY) }}
        />
      </motion.div>
      {collapsedLines !== undefined && overflows ? (
        <div className="flex justify-end">
          <Button variant="ghost" size="sm" className="-mr-3" onPress={toggle}>
            {expanded ? "Show less" : "Show more"}
          </Button>
        </div>
      ) : null}
    </>
  )
}
