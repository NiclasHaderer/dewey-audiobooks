import { motion } from "motion/react"
import { FC, ReactNode, useDeferredValue } from "react"
import { Redirect } from "wouter"
import { AuthorPreview } from "@dewey/components/author/author-preview.tsx"
import { BookPreview } from "@dewey/components/book/book-preview.tsx"
import { PreviewSkeleton } from "@dewey/components/generic/preview-skeleton"
import { LibraryResourceView } from "@dewey/components/library-resource-view.tsx"
import { swipePages } from "@dewey/components/menu/library-nav"
import { LibraryScreenHeader } from "@dewey/components/menu/library-screen-header"
import { ScrollRow } from "@dewey/components/scroll-row"
import { SeriesPreview } from "@dewey/components/series/series-preview.tsx"
import { useActiveLibraryId } from "@dewey/hooks/use-current-library"
import { useBreakpoint } from "@dewey/hooks/use-media-query"
import { usePageTitle } from "@dewey/hooks/use-page-title"
import { useSwipeNavigation } from "@dewey/hooks/use-swipe-navigation"
import { href } from "@dewey/hrefs"
import { useLibraries } from "@dewey/queries/library-queries"
import {
  useContinueListening,
  useNextInSeries,
  useRecentAuthors,
  useRecentBooks,
  useRecentSeries,
} from "@dewey/queries/resource-queries"

const PREVIEW_COUNT = 20
const ON_SCREEN_COUNT = 3
const PREVIEW_SPACING = "mx-3 align-top first:ml-0!"

const placeholders = (round?: boolean, subtitle?: boolean) =>
  Array.from({ length: 8 }, (_, index) => (
    <PreviewSkeleton key={index} size="small" round={round} subtitle={subtitle} className={PREVIEW_SPACING} />
  ))

// Rows that are often empty pass no placeholder, so they do not show up while loading only to vanish again. A failed
// load passes none either, or its skeletons would stay up for good.
const Row = <T,>({
  title,
  items,
  count,
  placeholder,
  render,
}: {
  title: string
  items: T[] | undefined
  count: number
  placeholder: ReactNode
  render: (item: T) => ReactNode
}) => {
  if (items?.length === 0 || (!items && !placeholder)) return null
  return <ScrollRow title={title}>{items ? items.slice(0, count).map(render) : placeholder}</ScrollRow>
}

export const Home: FC = () => {
  const libraryId = useActiveLibraryId()
  const { data: libraries } = useLibraries()
  const continueListening = useContinueListening()
  const { data: nextInSeries, isPending: nextInSeriesPending } = useNextInSeries()
  const recentBooks = useRecentBooks()
  const recentSeries = useRecentSeries()
  const recentAuthors = useRecentAuthors()
  const isDesktop = useBreakpoint("md")
  const { setElement, style, clipStyle } = useSwipeNavigation(isDesktop ? [] : swipePages(libraryId))
  usePageTitle("Home")
  // Mounting every preview of every row at once holds up the frame the page slides in, while each row only shows its
  // first few. The rest follow in a render React can interrupt, so it never blocks a frame for long.
  const settled = useDeferredValue(true, false)
  const count = settled ? PREVIEW_COUNT : ON_SCREEN_COUNT

  if (libraries?.length === 0) return <Redirect to={href("/libraries")} replace={true} />
  // The often empty rows at the top show no placeholder, so drawn before they load they would push every row below
  // down once they arrive. The page waits for them and the library's name instead.
  if (!libraries || continueListening === undefined || nextInSeriesPending) return null

  return (
    <LibraryResourceView libraryId={libraryId}>
      {libraryId ? <LibraryScreenHeader libraryId={libraryId} className="md:hidden" /> : null}
      <div style={clipStyle} className="-mx-5 px-5">
        <motion.div ref={setElement} style={style}>
          <Row
            title="Continue listening"
            items={continueListening}
            count={count}
            placeholder={null}
            render={book => (
              <BookPreview size="small" {...book} dismissable={true} className={PREVIEW_SPACING} key={book.id} />
            )}
          />
          <Row
            title="Next in series"
            items={nextInSeries}
            count={count}
            placeholder={null}
            render={book => <BookPreview size="small" {...book} className={PREVIEW_SPACING} key={book.id} />}
          />
          <Row
            title="Recently added"
            items={recentBooks.data}
            count={count}
            placeholder={recentBooks.isPending ? placeholders(false, true) : null}
            render={book => <BookPreview size="small" {...book} className={PREVIEW_SPACING} key={book.id} />}
          />
          <Row
            title="New series"
            items={recentSeries.data}
            count={count}
            placeholder={recentSeries.isPending ? placeholders() : null}
            render={series => <SeriesPreview size="small" {...series} className={PREVIEW_SPACING} key={series.id} />}
          />
          <Row
            title="New authors"
            items={recentAuthors.data}
            count={count}
            placeholder={recentAuthors.isPending ? placeholders(true) : null}
            render={author => <AuthorPreview size="small" {...author} className={PREVIEW_SPACING} key={author.id} />}
          />
        </motion.div>
      </div>
    </LibraryResourceView>
  )
}
