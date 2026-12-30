import { fromFormDate, unique } from "@/utils/utils.ts"
import {
  LayersIcon,
  BuildingIcon,
  CalendarIcon,
  ListOrderedIcon,
  LanguagesIcon,
  MicIcon,
  TagsIcon,
  UsersIcon,
  SearchIcon,
} from "lucide-react"
import { FC, ReactNode, useMemo, useRef, useState } from "react"
import { Book, BookDetailed, BookUpdate, MetadataBook, SeriesLink, UUID } from "@dewey/client"
import { queryClient } from "@dewey/client/query-client"
import { ChapterEdit, chapterMarks, formatShort, validateChapters } from "@dewey/components/book/chapter-edit"
import { GenericEdit, genericEditDialog } from "@dewey/components/generic/generic-edit.tsx"
import { AudibleIcon } from "@dewey/components/icons/audible"
import { coverCandidates } from "@dewey/components/input/cover-picker"
import { FieldGroup } from "@dewey/components/input/field-line"
import { ManagedInput } from "@dewey/components/input/managed-input"
import { MultiCombobox } from "@dewey/components/input/multi-combobox"
import { queries } from "@dewey/queries/query-definitions"
import {
  useAllAuthors,
  useAllGenres,
  useAllNarrators,
  useAllSeries,
  useBook,
  useCreateAuthor,
  useCreateSeries,
  useUpdateBook,
} from "@dewey/queries/resource-queries"
import { FormContext } from "../../hooks/use-form"
import { HtmlEditor } from "../html-editor"
import { BookResults, BookSearch } from "./book-search"

const mergeMetaIntoBook = ({ ...book }: BookUpdate, meta: MetadataBook): BookUpdate => {
  book.title = meta.title || book.title
  book.description = meta.description || book.description
  book.narrators = meta.narrators.length > 0 ? meta.narrators : book.narrators
  book.language = meta.language || book.language
  book.releaseDate = meta.releaseDate || book.releaseDate
  book.isbn = meta.isbn || book.isbn
  book.asin = meta.asin || book.asin
  book.publisher = meta.publisher || book.publisher
  book.providerRating = meta.providerRating ?? book.providerRating
  book.provider = meta.id.provider
  book.providerID = meta.id.itemID
  return book
}

const bookToUpdate = (book: BookDetailed): BookUpdate => {
  return {
    authors: book.authors.map(a => a.id),
    chapters: chapterMarks(book),
    cover: book.cover?.id ?? null,
    description: book.description,
    genres: book.genres,
    isbn: book.isbn,
    asin: book.asin,
    language: book.language,
    narrators: book.narrators,
    provider: book.provider,
    providerID: book.providerID,
    providerRating: book.providerRating,
    publisher: book.publisher,
    releaseDate: book.releaseDate,
    series: book.series.map(({ id, index }) => ({ id, index })),
    title: book.title,
  }
}

export const BookEdit: FC<{ book: BookDetailed }> = ({ book }) => {
  const updateBook = useUpdateBook()
  const createAuthor = useCreateAuthor()
  const createSeries = useCreateSeries()
  const { data: allAuthors } = useAllAuthors(book.libraryId)
  const { data: allSeries } = useAllSeries(book.libraryId)
  const same = (a: string, b: string) => a.localeCompare(b, undefined, { sensitivity: "base" }) === 0

  const latestSelect = useRef(0)
  const length = (ms: number | null) => {
    if (!ms) return null
    const minutes = Math.round(ms / 60_000)
    if (minutes === 0) return ` (${Math.round(ms / 1000)}s)`
    const hours = Math.floor(minutes / 60)
    return hours ? ` (${hours}h ${minutes % 60}min)` : ` (${minutes}min)`
  }
  const [matchRuntime, setMatchRuntime] = useState<number | null>(null)

  // Names the library does not know yet travel as "new:<name>" until Fill in, so picking a match creates nothing
  const NEW = "new:"
  const isNew = (id: string) => id.startsWith(NEW)
  const fresh = (name: string) => `${NEW}${name}` as UUID

  const matchAuthors = (meta: MetadataBook) =>
    unique((meta.authors ?? []).flatMap(author => (author.name ? [author.name] : []))).map(
      name => allAuthors?.find(author => same(author.name, name))?.id ?? fresh(name)
    )

  const matchSeries = (meta: MetadataBook) =>
    meta.series.flatMap(({ title, index }) =>
      title ? [{ id: allSeries?.find(series => same(series.title, title))?.id ?? fresh(title), index }] : []
    )

  const createNew = async (fields: BookUpdate): Promise<BookUpdate> => {
    const [authors, series] = await Promise.all([
      queryClient.fetchQuery(queries.authors.all(book.libraryId)),
      queryClient.fetchQuery(queries.series.all(book.libraryId)),
    ])
    const author = async (id: UUID) => {
      if (!isNew(id)) return id
      const name = id.slice(NEW.length)
      return (
        authors.find(known => same(known.name, name))?.id ??
        (await createAuthor.mutateAsync({ libraryId: book.libraryId, data: { name } })).id
      )
    }
    const link = async ({ id, index }: SeriesLink) => {
      if (!isNew(id)) return { id, index }
      const title = id.slice(NEW.length)
      const known = series.find(entry => same(entry.title, title))?.id
      return { id: known ?? (await createSeries.mutateAsync({ libraryId: book.libraryId, data: { title } })).id, index }
    }
    return {
      ...fields,
      authors: fields.authors && (await Promise.all(fields.authors.map(author))),
      series: fields.series && (await Promise.all(fields.series.map(link))),
    }
  }

  return (
    <GenericEdit
      title={`Edit ${book.title}`}
      initial={bookToUpdate(book)}
      options={{
        fromForm: {
          releaseDate: fromFormDate,
        },
        validate: {
          title: title => !!title || "Title is required",
          chapters: validateChapters(book.durationMs),
        },
      }}
      onSubmit={changes => updateBook.mutateAsync({ libraryId: book.libraryId, id: book.id, data: changes })}
      details={(form, cover) => <BookForm form={form} libraryId={book.libraryId} cover={cover} />}
      extraTabs={[
        {
          id: "chapters",
          label: "Chapters",
          fields: ["chapters"],
          content: form => <ChapterEdit form={form} book={book} />,
        },
      ]}
      cover={{
        field: "cover",
        kind: "cover",
        alt: "book",
        search: (show, searchNow) => (
          <BookSearch
            searchNow={searchNow}
            libraryId={book.libraryId}
            book={book.title}
            authors={book.authors.map(a => a.name)}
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
          authors: "Authors",
          series: "Series",
          genres: "Genres",
          description: "Description",
          narrators: "Narrators",
          language: "Language",
          releaseDate: "Release date",
          isbn: "ISBN",
          asin: "ASIN",
          publisher: "Publisher",
          providerRating: "Rating",
          chapters: "Chapters",
        },
        unchecked: ["chapters"],
        format: {
          chapters: (chapters, side) => (
            <div className="flex flex-col gap-1">
              <span>
                {chapters?.length} chapters
                <span className="text-muted-foreground text-xs">
                  {length(side === "before" ? book.durationMs : matchRuntime)}
                </span>
              </span>
              <ol className="max-h-40 overflow-y-auto text-xs">
                {chapters?.map((chapter, index) => (
                  <li key={index} className="flex gap-2">
                    <span className="w-14 shrink-0 tabular-nums">{formatShort(chapter.startMs)}</span>
                    <span className="truncate">{chapter.title || `Chapter ${index + 1}`}</span>
                  </li>
                ))}
              </ol>
            </div>
          ),
          authors: ids =>
            ids
              ?.map(id =>
                isNew(id) ? `${id.slice(NEW.length)} (new)` : (allAuthors?.find(author => author.id === id)?.name ?? id)
              )
              .join(", "),
          series: links =>
            links
              ?.map(link => {
                const name = isNew(link.id)
                  ? `${link.id.slice(NEW.length)} (new)`
                  : (allSeries?.find(series => series.id === link.id)?.title ?? link.id)
                return link.index ? `${name} #${link.index}` : name
              })
              .join(", "),
        },
        search: (_, onSelect) => (
          <BookSearch
            searchNow
            libraryId={book.libraryId}
            book={book.title}
            authors={book.authors.map(a => a.name)}
            show={(results, loading) => (
              <BookResults
                results={results}
                loading={loading}
                onSelect={async bookMeta => {
                  const click = ++latestSelect.current
                  if (!bookMeta) return onSelect(null)
                  const found = await queryClient
                    .fetchQuery(queries.metadataChapters(book.libraryId, bookMeta.id))
                    .catch(() => null)
                  if (click !== latestSelect.current) return
                  setMatchRuntime(found?.runtimeMs ?? null)
                  const authors = matchAuthors(bookMeta)
                  const series = matchSeries(bookMeta)
                  onSelect({
                    id: bookMeta.id,
                    merge: fields => ({
                      ...mergeMetaIntoBook(fields, bookMeta),
                      chapters: found?.chapters.length ? found.chapters : fields.chapters,
                      authors: authors.length ? authors : fields.authors,
                      series: series.length ? series : fields.series,
                    }),
                    cover: bookMeta.coverURL,
                    finish: createNew,
                  })
                }}
              />
            )}
          />
        ),
      }}
    />
  )
}

// Menus only hold the listed book, but the editor needs its chapters.
const LoadedBookEdit: FC<{ book: Book }> = ({ book }) => {
  const { data } = useBook(book.libraryId, book.id)
  return data ? <BookEdit book={data} /> : null
}

export const BookEditDialog = genericEditDialog(LoadedBookEdit)

// The chip is a row of react-aria's tag grid, which would take Backspace as removing the chip and letters as
// typeahead, so keys stay with the input.
const SeriesNumberInput: FC<{ initial: number | null; onChange: (index: number | null) => void }> = ({
  initial,
  onChange,
}) => {
  const [text, setText] = useState(initial?.toString() ?? "")
  return (
    <label className="text-muted-foreground flex items-center">
      #
      <input
        aria-label="Number in series"
        inputMode="decimal"
        placeholder="-"
        value={text}
        onKeyDown={event => event.stopPropagation()}
        onPointerDown={event => event.stopPropagation()}
        onChange={event => {
          const next = event.target.value.replace(",", ".")
          if (next !== "" && !/^\d*\.?\d*$/.test(next)) return
          setText(next)
          onChange(next === "" || next === "." ? null : Number(next))
        }}
        style={{ width: `${Math.max(1, text.length) + 0.5}ch` }}
        className="text-foreground placeholder:text-muted-foreground bg-transparent tabular-nums outline-none"
      />
    </label>
  )
}

// Narrators and genres are plain names, so a created one only has to show up as an option until the book is saved.
const useNameOptions = (known: { name: string }[] | undefined, selected: string[] | null | undefined) => {
  const [created, setCreated] = useState<string[]>([])
  const options = useMemo(
    () =>
      unique([...(known ?? []).map(entry => entry.name), ...created, ...(selected ?? [])]).map(name => ({
        id: name,
        label: name,
      })),
    [known, created, selected]
  )
  const create = (name: string) => {
    setCreated(names => [...names, name])
    return Promise.resolve(name)
  }
  return { options, create }
}

const BookForm: FC<{ form: FormContext<BookUpdate>; libraryId: UUID; cover: ReactNode }> = ({
  form,
  libraryId,
  cover,
}) => {
  const { data: authors } = useAllAuthors(libraryId)
  const { data: series } = useAllSeries(libraryId)
  const { data: genres } = useAllGenres(libraryId)
  const { data: narrators } = useAllNarrators(libraryId)
  const createAuthor = useCreateAuthor()
  const createSeries = useCreateSeries()

  const authorOptions = useMemo(() => (authors ?? []).map(author => ({ id: author.id, label: author.name })), [authors])
  const seriesOptions = useMemo(() => (series ?? []).map(entry => ({ id: entry.id, label: entry.title })), [series])
  const links = form.fields.series ?? []
  const genreNames = useNameOptions(genres, form.fields.genres)
  const narratorNames = useNameOptions(narrators, form.fields.narrators)

  return (
    <>
      <div className="mb-4 flex flex-col md:flex-row">
        {cover}
        <div className="min-w-0 grow">
          <FieldGroup className="max-md:mt-4">
            <ManagedInput name="title" label="Title" leftIcon={<SearchIcon />} />
            <MultiCombobox
              label="Authors"
              leftIcon={<UsersIcon />}
              options={authorOptions}
              value={form.fields.authors ?? []}
              onChange={authors => form.setFields({ authors })}
              onCreate={async name => (await createAuthor.mutateAsync({ libraryId, data: { name } })).id}
            />
            <MultiCombobox
              label="Series"
              leftIcon={<LayersIcon />}
              options={seriesOptions}
              value={links.map(link => link.id)}
              onChange={ids =>
                form.setFields({
                  series: ids.map(id => ({ id, index: links.find(link => link.id === id)?.index ?? null })),
                })
              }
              onCreate={async title => (await createSeries.mutateAsync({ libraryId, data: { title } })).id}
              chipExtra={id => (
                <SeriesNumberInput
                  initial={links.find(link => link.id === id)?.index ?? null}
                  onChange={index =>
                    form.setFields({ series: links.map(link => (link.id === id ? { ...link, index } : link)) })
                  }
                />
              )}
            />
            <MultiCombobox
              label="Narrators"
              leftIcon={<MicIcon />}
              options={narratorNames.options}
              value={form.fields.narrators ?? []}
              onChange={narrators => form.setFields({ narrators })}
              onCreate={narratorNames.create}
            />
            <MultiCombobox
              label="Genres"
              leftIcon={<TagsIcon />}
              options={genreNames.options}
              value={form.fields.genres ?? []}
              onChange={genres => form.setFields({ genres })}
              onCreate={genreNames.create}
            />
            <ManagedInput name="language" label="Language" leftIcon={<LanguagesIcon />} />
            <ManagedInput name="releaseDate" type="date" label="Release Date" leftIcon={<CalendarIcon />} />
            <ManagedInput name="isbn" label="ISBN" leftIcon={<ListOrderedIcon />} />
            <ManagedInput name="asin" label="ASIN" leftIcon={<AudibleIcon />} />
            <ManagedInput name="publisher" label="Publisher" leftIcon={<BuildingIcon />} />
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
