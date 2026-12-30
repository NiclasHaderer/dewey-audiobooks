import { BookIcon, HashIcon, SearchIcon } from "lucide-react"
import { FC, ReactNode } from "react"
import { MetadataSeries, Series, SeriesUpdate } from "@dewey/client"
import { GenericEdit, genericEditDialog } from "@dewey/components/generic/generic-edit.tsx"
import { coverCandidates } from "@dewey/components/input/cover-picker"
import { FieldGroup } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { useUpdateSeries } from "@dewey/queries/resource-queries"
import { FormContext } from "../../hooks/use-form"
import { fromFormNumber } from "../../utils/utils"
import { HtmlEditor } from "../html-editor"
import { SeriesResults, SeriesSearch } from "./series-search"

const mergeMetaIntoSeries = ({ ...series }: SeriesUpdate, seriesMetadata: MetadataSeries): SeriesUpdate => {
  series.description = seriesMetadata.description ?? series.description
  series.title = seriesMetadata.title ?? series.title
  series.primaryWorks = seriesMetadata.primaryWorks ?? series.primaryWorks
  series.totalBooks = seriesMetadata.totalBooks ?? series.totalBooks
  series.provider = seriesMetadata.id.provider ?? series.provider
  series.providerID = seriesMetadata.id.itemID ?? series.providerID
  return series
}

const seriesToUpdate = (series: Series): SeriesUpdate => {
  return {
    cover: series.cover?.id ?? null,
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
      title={`Edit ${series.title}`}
      details={(form, cover) => <SeriesForm form={form} cover={cover} />}
      cover={{
        field: "cover",
        kind: "series",
        alt: "series",
        search: (show, searchNow) => (
          <SeriesSearch
            searchNow={searchNow}
            libraryId={series.libraryId}
            series={series.title}
            authors={series.authors.map(a => a.name)}
            show={(results, loading) =>
              show(
                coverCandidates(results, result => result.coverURL),
                loading
              )
            }
          />
        ),
      }}
      match={{
        labels: {
          title: "Title",
          description: "Description",
          primaryWorks: "Primary works",
          totalBooks: "Total books",
        },
        search: (form, onSelect) => (
          <SeriesSearch
            searchNow
            libraryId={series.libraryId}
            series={form.fields.title}
            authors={series.authors.map(a => a.name)}
            show={(results, loading) => (
              <SeriesResults
                results={results}
                loading={loading}
                onSelect={seriesMeta =>
                  onSelect(
                    seriesMeta && {
                      id: seriesMeta.id,
                      merge: fields => mergeMetaIntoSeries(fields, seriesMeta),
                      cover: seriesMeta.coverURL,
                    }
                  )
                }
              />
            )}
          />
        ),
      }}
    />
  )
}

export const SeriesEditDialog = genericEditDialog(SeriesEdit)

const SeriesForm: FC<{ form: FormContext<SeriesUpdate>; cover: ReactNode }> = ({ form, cover }) => {
  return (
    <>
      <div className="mb-4 flex flex-col md:flex-row">
        {cover}
        <div className="min-w-0 grow">
          <FieldGroup className="max-md:mt-4">
            <ManagedInput name="title" label="Title" leftIcon={<SearchIcon />} />
            <ManagedInput name="primaryWorks" type="number" min="0" label="Primary Works" leftIcon={<HashIcon />} />
            <ManagedInput name="totalBooks" type="number" min="0" label="Total Books" leftIcon={<BookIcon />} />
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
