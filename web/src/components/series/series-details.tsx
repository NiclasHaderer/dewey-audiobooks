import { UUID } from "@/client"
import { BookPreview } from "@/components/book/book-preview.tsx"
import { DetailLayout, detailLabel } from "@/components/detail/detail-layout"
import { DetailList } from "@/components/detail/detail-list.tsx"
import { DetailSkeleton } from "@/components/detail/detail-skeleton"
import { HtmlViewer } from "@/components/html-editor"
import { ResponsiveGrid } from "@/components/responsive-grid"
import { useAutoMatchSeries, useSeries } from "@/queries/resource-queries"
import { pluralize } from "@/utils/utils.ts"
import { FC } from "react"
import { PreviewGridSkeleton } from "@dewey/components/generic/preview-skeleton"
import { ResourceActions } from "@dewey/components/generic/resource-actions"
import { useEditOpener } from "@dewey/components/settings/settings-edit"
import { QueryError } from "@dewey/components/status-page.tsx"
import { useCoverSrc } from "@dewey/downloads"
import { useEntityPage } from "@dewey/hooks/use-entity-page"
import { href } from "@dewey/hrefs"
import { entityEditHref, entityHref } from "@dewey/lib/entity-href"

const loadSeriesEdit = () => import("./series-edit").then(module => module.SeriesEditDialog)

export const SeriesDetails: FC<{ seriesId: UUID; libraryId: UUID }> = ({ seriesId, libraryId }) => {
  const { data: series, error, refetch, isLoadingError, isPending } = useSeries(libraryId, seriesId)
  const autoMatchSeries = useAutoMatchSeries()
  const openEdit = useEditOpener()
  const cover = useCoverSrc()
  useEntityPage("series", libraryId, seriesId, series?.title)

  if (isLoadingError) return <QueryError error={error} onRetry={refetch} />
  if (isPending)
    return (
      <DetailSkeleton>
        <PreviewGridSkeleton subtitle />
      </DetailSkeleton>
    )

  const years = series.yearRange ? `${series.yearRange.start} - ${series.yearRange.end}` : null

  const stats: { label: string; value: string | number }[] = []
  if (years) stats.push({ label: "Published", value: years })
  if (series.totalBooks) stats.push({ label: "Total works", value: series.totalBooks })
  if (series.primaryWorks) stats.push({ label: "Primary works", value: series.primaryWorks })

  return (
    <DetailLayout
      title={series.title}
      image={cover(series.coverID)}
      placeholder="series"
      subtitle={
        series.authors.length > 0 ? (
          <DetailList
            prefix="Written by"
            items={series.authors.map(author => ({
              key: author.id,
              label: author.name,
              href: entityHref("authors", libraryId, author.id, author.name),
            }))}
          />
        ) : null
      }
      credit={
        <>
          {series.narrators.length > 0 ? (
            <DetailList
              prefix="Narrated by"
              items={series.narrators.map(narrator => ({
                key: narrator,
                label: narrator,
                href: href("/libraries/:libraryId/narrators/:narratorName", { libraryId, narratorName: narrator }),
              }))}
            />
          ) : null}
          {stats.map(stat => (
            <span key={stat.label} className="whitespace-nowrap">
              <span className="text-muted-foreground">{stat.label} </span>
              <span className="text-foreground">{stat.value}</span>
            </span>
          ))}
        </>
      }
      body={series.description ? <HtmlViewer className="prose-sm" content={series.description} /> : null}
      actions={
        <ResourceActions
          libraryId={libraryId}
          id={series.id}
          label="series"
          autoMatch={autoMatchSeries}
          onEdit={() => openEdit(entityEditHref("series", libraryId, series.id), loadSeriesEdit, { series })}
        />
      }
    >
      <section>
        <h2 className={`${detailLabel} pb-3`}>{pluralize(series.books.length, "Book")}</h2>
        <ResponsiveGrid>
          {series.books.map((book, k) => (
            <BookPreview {...book} inSeries={series.id} key={k} />
          ))}
        </ResponsiveGrid>
      </section>
    </DetailLayout>
  )
}

export default SeriesDetails
