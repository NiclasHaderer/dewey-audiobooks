import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { useMemo } from "react"
import { Api, Book, Order, UUID } from "@dewey/client"
import { bookDownloads } from "@dewey/downloads"
import { playback, usePlayback } from "@dewey/playback"
import { usePagedList } from "./paged-list-query"
import { invalidates, NameResource, queries } from "./query-definitions"

type Named = { singular: string }
type UpdateFn<U> = (params: { libraryId: UUID; id: UUID }, body: U) => Promise<unknown>
type AutoMatchFn = (params: { libraryId: UUID; id: UUID }) => Promise<unknown>
type CreateFn<C, R> = (params: { libraryId: UUID }, body: C) => Promise<R>

const useResourceUpdate = <U>({ singular }: Named, updateFn: UpdateFn<U>) =>
  useMutation({
    meta: { action: `save the ${singular}`, invalidates: invalidates.libraryContent },
    mutationFn: ({ libraryId, id, data }: { libraryId: UUID; id: UUID; data: U }) => updateFn({ libraryId, id }, data),
  })

const useResourceAutoMatch = ({ singular }: Named, autoMatchFn: AutoMatchFn) =>
  useMutation({
    meta: { action: `auto match the ${singular}`, invalidates: invalidates.libraryContent },
    mutationFn: ({ libraryId, id }: { libraryId: UUID; id: UUID }) => autoMatchFn({ libraryId, id }),
  })

const useResourceCreate = <C, R>({ singular }: Named, createFn: CreateFn<C, R>) =>
  useMutation({
    meta: { action: `create the ${singular}`, invalidates: invalidates.libraryContent },
    mutationFn: ({ libraryId, data }: { libraryId: UUID; data: C }) => createFn({ libraryId }, data),
  })

export const useAllAuthors = (libraryId: UUID) => useQuery(queries.authors.all(libraryId))
export const useAllSeries = (libraryId: UUID) => useQuery(queries.series.all(libraryId))
export const useAllGenres = (libraryId: UUID) => useQuery(queries.genres.all(libraryId))
export const useAllNarrators = (libraryId: UUID) => useQuery(queries.narrators.all(libraryId))

export const useSetBookFinished = () =>
  useMutation({
    meta: { action: "update the play state", invalidates: invalidates.playState },
    mutationFn: async ({ libraryId, id, finished }: { libraryId: UUID; id: UUID; finished: boolean }) => {
      // Playback would keep writing the current position and the server would clear the finish
      // again, so the book has to leave the player before it is marked.
      if (finished && usePlayback.getState().book?.id === id) playback.stop({ sync: false })
      await bookDownloads.changePlayState({ libraryId, id }, { finished })
    },
  })

export const useDismissBook = () =>
  useMutation({
    meta: { action: "remove the book from continue listening", invalidates: invalidates.continueListening },
    mutationFn: async ({ libraryId, id }: { libraryId: UUID; id: UUID }) => {
      // Every position the player writes would clear the dismissal again.
      if (usePlayback.getState().book?.id === id) playback.stop({ sync: false })
      await Api.setBookDismissed({ libraryId, id }, { dismissed: true })
    },
  })

export const useSetBookRating = () =>
  useMutation({
    meta: { action: "save your rating", invalidates: invalidates.playState },
    mutationFn: ({ libraryId, id, rating }: { libraryId: UUID; id: UUID; rating: number | null }) =>
      Api.setBookRating({ libraryId, id }, { rating }),
  })

export const useResetBookProgress = () =>
  useMutation({
    meta: { action: "reset the progress", invalidates: invalidates.playState },
    mutationFn: async ({ libraryId, id }: { libraryId: UUID; id: UUID }) => {
      await bookDownloads.changePlayState({ libraryId, id }, { positionMs: 0 })
    },
  })

// The book playing right now is pinned to the front rather than waited for: the server only
// lists a book once it has stored progress for it, so any refetch during the first moments of
// playback would otherwise drop it back out of the row. Undefined while the first load runs.
export const useContinueListening = (): Book[] | undefined => {
  const queryClient = useQueryClient()
  const current = usePlayback(state => state.book)
  const { data, isPending } = useQuery(queries.continueListening)

  return useMemo(() => {
    if (isPending) return undefined
    const list = data ?? []
    if (!current) return list

    const playing =
      list.find(book => book.id === current.id) ??
      queryClient.getQueryData(queries.books.detail(current.libraryId, current.id).queryKey)
    if (!playing) return list

    return [playing, ...list.filter(book => book.id !== current.id)]
  }, [isPending, data, current, queryClient])
}

export const useNextInSeries = () => useQuery(queries.nextInSeries)
export const useRecentBooks = () => useQuery(queries.recentlyAdded.books)
export const useRecentSeries = () => useQuery(queries.recentlyAdded.series)
export const useRecentAuthors = () => useQuery(queries.recentlyAdded.authors)

export const useBooks = (libraryId: UUID, order: Order = "ASC") => usePagedList(queries.books, libraryId, order)
export const useBook = (libraryId: UUID, id: UUID) => useQuery(queries.books.detail(libraryId, id))
export const useBookFiles = (libraryId: UUID, id: UUID, enabled: boolean) =>
  useQuery({ ...queries.bookFiles(libraryId, id), enabled })
export const useUpdateBook = () => useResourceUpdate(queries.books, Api.updateBook)
export const useAutoMatchBook = () => useResourceAutoMatch(queries.books, Api.autoMatchBook)

export const useSeriesList = (libraryId: UUID, order: Order = "ASC") => usePagedList(queries.series, libraryId, order)
export const useSeries = (libraryId: UUID, id: UUID) => useQuery(queries.series.detail(libraryId, id))
export const useUpdateSeries = () => useResourceUpdate(queries.series, Api.updateSeries)
export const useAutoMatchSeries = () => useResourceAutoMatch(queries.series, Api.autoMatchSeries)
export const useCreateSeries = () => useResourceCreate(queries.series, Api.createSeries)

export const useAuthors = (libraryId: UUID, order: Order = "ASC") => usePagedList(queries.authors, libraryId, order)
export const useAuthor = (libraryId: UUID, id: UUID) => useQuery(queries.authors.detail(libraryId, id))
export const useUpdateAuthor = () => useResourceUpdate(queries.authors, Api.updateAuthor)
export const useAutoMatchAuthor = () => useResourceAutoMatch(queries.authors, Api.autoMatchAuthor)
export const useCreateAuthor = () => useResourceCreate(queries.authors, Api.createAuthor)

export const useNameList = (resource: NameResource, libraryId: UUID, order: Order) =>
  usePagedList(queries[resource], libraryId, order)
export const useNameDetail = (resource: NameResource, libraryId: UUID, name: string) =>
  useQuery(queries[resource].detail(libraryId, name))
