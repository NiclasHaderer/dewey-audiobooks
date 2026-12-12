import { UUID } from "@dewey/client"
import { SeriesEdit } from "@dewey/components/series/series-edit"
import { EditPage } from "@dewey/components/settings/settings-edit"
import { useSeries } from "@dewey/queries/resource-queries"

export const EditSeriesOutlet = ({ libraryId, seriesId }: { libraryId: UUID; seriesId: UUID }) => {
  const { data: series } = useSeries(libraryId, seriesId)
  return (
    series && (
      <EditPage back={`/libraries/${libraryId}/series/${seriesId}`}>
        <SeriesEdit series={series} />
      </EditPage>
    )
  )
}
