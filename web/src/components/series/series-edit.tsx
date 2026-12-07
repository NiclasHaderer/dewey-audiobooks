import { BookIcon, HashIcon, SearchIcon } from "lucide-react"
import { FC } from "react"
import { MetadataSeries, Series, SeriesUpdate } from "@dewey/client"
import { GenericEdit, genericEditDialog } from "@dewey/components/generic/generic-edit.tsx"
import { CoverPicker } from "@dewey/components/input/cover-picker"
import { FieldGroup } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { useUpdateSeries } from "@dewey/queries/resource-queries"
import { FormContext } from "../../hooks/use-form"
import { fromFormNumber } from "../../utils/utils"
import { HtmlEditor } from "../html-editor"
import { SeriesSearch } from "./series-search"

const mergeMetaIntoSeries = ({ ...series }: SeriesUpdate, seriesMetadata: MetadataSeries): SeriesUpdate => {
  series.description = seriesMetadata.description ?? series.description
  series.title = seriesMetadata.title ?? series.title
  series.cover = seriesMetadata.coverURL ?? series.cover
  series.primaryWorks = seriesMetadata.primaryWorks ?? series.primaryWorks
  series.totalBooks = seriesMetadata.totalBooks ?? series.totalBooks
  series.provider = seriesMetadata.id.provider ?? series.provider
  series.providerID = seriesMetadata.id.itemID ?? series.providerID
  return series
}

const seriesToUpdate = (series: Series): SeriesUpdate => {
  return {
    cover: series.coverID,
    description: series.description,
    primaryWorks: series.primaryWorks,
    provider: series.provider,
    providerID: series.providerID,
    title: series.title,
    totalBooks: series.totalBooks,
  }
}

export const SeriesEdit: FC<{ series: Series }> = ({ series }) => {
  const updateSeries = useUpdateSeries()

  return (
    <GenericEdit
      initial={seriesToUpdate(series)}
      options={{
        fromForm: {
          primaryWorks: fromFormNumber,
          totalBooks: fromFormNumber,
        },
        validate: { title: title => !!title || "Title is required" },
      }}
      onSubmit={changes => updateSeries.mutateAsync({ libraryId: series.libraryId, id: series.id, data: changes })}
      title="Edit Series"
      information={form => <SeriesForm form={form} />}
      search={(form, onSelect) => (
        <SeriesSearch
          libraryId={series.libraryId}
          series={form.fields.title}
          authors={series.authors.map(a => a.name)}
          onSelect={seriesMeta => {
            form.setAllFields(mergeMetaIntoSeries(form.fields, seriesMeta))
            onSelect()
          }}
        />
      )}
    />
  )
}

export const SeriesEditDialog = genericEditDialog(SeriesEdit)

const SeriesForm: FC<{ form: FormContext<SeriesUpdate> }> = ({ form }) => {
  return (
    <>
      <div className="flex flex-col md:flex-row">
        <CoverPicker alt="series" value={form.fields.cover} onChange={cover => form.setFields({ cover })} />
        <div className="min-w-0 grow">
          <FieldGroup className="max-md:mt-4">
            <ManagedInput name="title" labelClassName="w-28" label="Title" leftIcon={<SearchIcon />} />
            <ManagedInput
              name="primaryWorks"
              type="number"
              min="0"
              labelClassName="w-28"
              label="Primary Works"
              leftIcon={<HashIcon />}
            />
            <ManagedInput
              name="totalBooks"
              type="number"
              min="0"
              labelClassName="w-28"
              label="Total Books"
              leftIcon={<BookIcon />}
            />
          </FieldGroup>
        </div>
      </div>

      <HtmlEditor
        placeholder="Description"
        value={form.fields.description}
        onChange={description => form.setFields({ description })}
      />
    </>
  )
}
