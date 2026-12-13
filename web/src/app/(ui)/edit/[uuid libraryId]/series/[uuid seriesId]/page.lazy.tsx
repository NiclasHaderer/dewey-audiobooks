import { UUID } from "@dewey/client"
import { SeriesEdit } from "@dewey/components/series/series-edit"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { entityHref } from "@dewey/lib/entity-href"
import { useSeries } from "@dewey/queries/resource-queries"

export const EditSeriesOutlet = ({ libraryId, seriesId }: { libraryId: UUID; seriesId: UUID }) => {
  const { data: series } = useSeries(libraryId, seriesId)
  return (
    series && (
      <EditPage back={entityHref("series", libraryId, seriesId, series.title)}>
        <SeriesEdit series={series} />
      </EditPage>
    )
  )
}
