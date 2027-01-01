import { infiniteQueryOptions, keepPreviousData, queryOptions } from "@tanstack/react-query"
import webLicensesUrl from "@dewey/assets/third-party-licenses.json?url"
import { Api, MetadataAgentID, Order, PaginatedResponse, publicApi, Sort, ThirdPartyLicense, UUID } from "@dewey/client"
import { lastKnown, orOffline } from "@dewey/client/offline"
import { bookDownloads, offlineLibrary } from "@dewey/downloads"
import { DaySpan } from "@dewey/lib/listening-days"
import { appSettings } from "@dewey/state/app-settings"

type Resource = "books" | "series" | "authors"
export type NameResource = "narrators" | "genres"
type LibraryResource = Resource | NameResource

type ListFn<T> = (params: {
  libraryId: UUID
  limit?: number
  offset?: number
  order?: Order
  showInvisible?: boolean
}) => Promise<PaginatedResponse<T>>

const PAGE_SIZE = 30
const HISTORY_PAGE_SIZE = 50
const RANKING_SIZE = 50
const NAME_PAGE_SIZE = 50

const timeZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone

const libraryContent = ["library"] as const
const librarySearches = ["library-search"] as const

const listAllPages = async <T>(listFn: ListFn<T>, libraryId: UUID, showInvisible?: boolean): Promise<T[]> => {
  const pageSize = 500
  const first = await listFn({ libraryId, limit: pageSize, offset: 0, order: "ASC", showInvisible })
  if (first.items.length === 0 || first.items.length >= first.total) return first.items

  const offsets: number[] = []
  for (let offset = first.items.length; offset < first.total; offset += pageSize) offsets.push(offset)
  const rest = await Promise.all(
    offsets.map(offset => listFn({ libraryId, limit: pageSize, offset, order: "ASC", showInvisible }))
  )
  return [first, ...rest].flatMap(page => page.items)
}

const offlinePage = <T>(items: T[], order: Order, offset: number, limit: number): PaginatedResponse<T> => ({
  items: (order === "ASC" ? items : [...items].reverse()).slice(offset, offset + limit),
  total: items.length,
  offset,
  limit,
})

const libraryResource = <T, D, K extends string>(
  resource: LibraryResource,
  singular: string,
  pageSize: number,
  listFn: ListFn<T>,
  getFn: (libraryId: UUID, key: K) => Promise<D>,
  offline: { list: (libraryId: UUID) => Promise<T[]>; get?: (libraryId: UUID, key: K) => Promise<D | undefined> }
) => {
  const scope = (libraryId: UUID) => [...libraryContent, libraryId, resource] as const
  return {
    resource,
    singular,
    pageSize,
    page: (libraryId: UUID, order: Order, offset: number) =>
      queryOptions({
        queryKey: [...scope(libraryId), "list", { order }, offset] as const,
        queryFn: () =>
          orOffline(
            () => listFn({ libraryId, limit: pageSize, offset, order }),
            async () => offlinePage(await offline.list(libraryId), order, offset, pageSize)
          ),
        meta: { action: `load ${resource}` },
      }),
    all: (libraryId: UUID) =>
      queryOptions({
        queryKey: [...scope(libraryId), "all"] as const,
        queryFn: () => listAllPages(listFn, libraryId, true),
        meta: { action: `load ${resource}` },
      }),
    detail: (libraryId: UUID, key: K) =>
      queryOptions({
        queryKey: [...scope(libraryId), "detail", key] as const,
        queryFn: () =>
          orOffline(
            () => getFn(libraryId, key),
            () => offline.get?.(libraryId, key)
          ),
        meta: { action: `load the ${singular}` },
      }),
  }
}

export type PagedQueries<T> = Pick<
  ReturnType<typeof libraryResource<T, unknown, string>>,
  "resource" | "singular" | "pageSize" | "page" | "all"
>

// Under the library content, so whatever changes a book or the progress on one refreshes it too
const recentlyAdded = <T>(
  resource: Resource,
  listFn: (params: { sort: Sort; order: Order }) => Promise<PaginatedResponse<T>>,
  pick: (offline: Awaited<ReturnType<typeof offlineLibrary.recentlyAdded>>) => T[]
) =>
  queryOptions({
    queryKey: [...libraryContent, "recently-added", resource] as const,
    queryFn: () =>
      orOffline(
        async () => (await listFn({ sort: "ADDED", order: "DESC" })).items,
        async () => pick(await offlineLibrary.recentlyAdded())
      ),
    meta: { action: `load the recently added ${resource}` },
  })

const metadataSearchKey = (resource: Resource, libraryId: UUID, params: object) =>
  ["metadata-search", resource, libraryId, params] as const

export const queries = {
  currentUser: queryOptions({
    queryKey: ["current-user"] as const,
    ...lastKnown("current-user", () => Api.getCurrentUser()),
    meta: { action: "load your profile" },
    staleTime: 5 * 60_000,
  }),
  appSettings: queryOptions({
    queryKey: ["app-settings"] as const,
    queryFn: appSettings.fetch,
    // The copy on this device answers at once, and counts as stale so the server's copy follows.
    initialData: appSettings.stored,
    initialDataUpdatedAt: 0,
    meta: { action: "load your app settings" },
    staleTime: 5 * 60_000,
  }),
  registration: queryOptions({
    queryKey: ["registration"] as const,
    queryFn: () => publicApi("").getRegistration(),
    meta: { action: "check whether you can register" },
  }),
  users: queryOptions({
    queryKey: ["users"] as const,
    queryFn: () => Api.listUsers(),
    meta: { action: "load users" },
  }),
  listeningDays: queryOptions({
    queryKey: ["listening-days"] as const,
    queryFn: () => Api.getListeningDays({ timeZone: timeZone() }),
    meta: { action: "load how long you listened" },
  }),
  listeningHistory: (span: DaySpan) =>
    infiniteQueryOptions({
      queryKey: ["listening-history", span] as const,
      queryFn: ({ pageParam }) =>
        Api.getListeningHistory({ ...span, timeZone: timeZone(), limit: HISTORY_PAGE_SIZE, offset: pageParam }),
      initialPageParam: 0,
      placeholderData: keepPreviousData,
      getNextPageParam: ({ offset, limit, total }) => (offset + limit < total ? offset + limit : undefined),
      meta: { action: "load your listening history" },
    }),
  listenedBooks: (span: DaySpan) =>
    queryOptions({
      queryKey: ["listened-books", span] as const,
      queryFn: () => Api.listListenedBooks({ ...span, timeZone: timeZone(), limit: RANKING_SIZE }),
      placeholderData: keepPreviousData,
      meta: { action: "load the books you listened to" },
    }),
  sessions: queryOptions({
    queryKey: ["sessions"] as const,
    queryFn: () => Api.listSessions(),
    meta: { action: "load the devices you are logged in on" },
  }),
  accessTokens: queryOptions({
    queryKey: ["access-tokens"] as const,
    queryFn: () => Api.listAccessTokens(),
    meta: { action: "load your access tokens" },
  }),
  libraries: queryOptions({
    queryKey: ["libraries"] as const,
    ...lastKnown("libraries", () => Api.listLibraries()),
    meta: { action: "load your libraries" },
    staleTime: 5 * 60_000,
  }),
  continueListening: queryOptions({
    queryKey: ["continue-listening"] as const,
    ...lastKnown("continue-listening", () => appSettings.settled().then(() => Api.getContinueListening({}))),
    meta: { action: "load continue listening" },
  }),
  // Finishing a book offline does not reach the server's series order, so offline there is no next book.
  nextInSeries: queryOptions({
    queryKey: [...libraryContent, "next-in-series"] as const,
    ...lastKnown(
      "next-in-series",
      () => Api.getNextInSeries({}),
      () => []
    ),
    meta: { action: "load the next books in your series" },
  }),
  recentlyAdded: {
    books: recentlyAdded("books", Api.listBooksInAllLibraries, offline => offline.books),
    series: recentlyAdded("series", Api.listSeriesInAllLibraries, offline => offline.series),
    authors: recentlyAdded("authors", Api.listAuthorsInAllLibraries, offline => offline.authors),
  },

  metadataAgents: queryOptions({
    queryKey: ["metadata-agents"] as const,
    queryFn: () => Api.listMetadataAgents(),
    meta: { action: "load metadata agents" },
  }),
  fileScanners: queryOptions({
    queryKey: ["file-scanners"] as const,
    queryFn: () => Api.listFileScanners(),
    meta: { action: "load file scanners" },
  }),
  bookFiles: (libraryId: UUID, id: UUID) =>
    queryOptions({
      queryKey: [...libraryContent, libraryId, "books", "files", id] as const,
      queryFn: () => Api.listBookFiles({ libraryId, id }),
      meta: { action: "load the files of the book" },
    }),
  folders: (path: string) =>
    queryOptions({
      queryKey: ["folders", path] as const,
      queryFn: () => Api.listFoldersAtACertainPath({ path }),
      meta: { action: "load folders" },
    }),

  serverVersion: queryOptions({
    queryKey: ["server-version"] as const,
    queryFn: () => Api.getApiVersion(),
    meta: { action: "load the server's version" },
  }),
  serverSettings: queryOptions({
    queryKey: ["server-settings"] as const,
    queryFn: () => Api.getServerSettings(),
    meta: { action: "load the server settings" },
  }),
  jobSchedule: queryOptions({
    queryKey: ["job-schedule"] as const,
    queryFn: () => Api.getJobSchedule(),
    meta: { action: "load the schedule" },
    // The next run moves on once it has started
    refetchInterval: 60_000,
  }),
  jobSchedulePreview: (scanCron: string) =>
    queryOptions({
      queryKey: ["job-schedule-preview", scanCron] as const,
      queryFn: () => Api.previewJobSchedule({ scanCron }),
      meta: { action: "check the schedule" },
    }),
  serverLicenses: queryOptions({
    queryKey: ["licenses", "server"] as const,
    queryFn: () => Api.listThirdPartyLicenses(),
    meta: { action: "load server licenses" },
  }),
  webLicenses: queryOptions({
    queryKey: ["licenses", "web"] as const,
    queryFn: (): Promise<ThirdPartyLicense[]> => fetch(webLicensesUrl).then(response => response.json()),
    meta: { action: "load web licenses" },
    staleTime: Infinity,
  }),

  librarySearch: (q: string) =>
    queryOptions({
      queryKey: [...librarySearches, q] as const,
      queryFn: () =>
        orOffline(
          () => Api.searchInAllLibraries({ query: q }),
          () => offlineLibrary.search(q)
        ),
      meta: { action: "run the search" },
    }),

  metadataSearch: {
    authors: (libraryId: UUID, params: { query: string }) =>
      queryOptions({
        queryKey: metadataSearchKey("authors", libraryId, params),
        queryFn: () => Api.searchAuthorMetadata({ ...params, libraryId }),
        meta: { action: "search for author metadata" },
      }),
    books: (libraryId: UUID, params: { query: string; authorName?: string }) =>
      queryOptions({
        queryKey: metadataSearchKey("books", libraryId, params),
        queryFn: () => Api.searchBookMetadata({ ...params, libraryId }),
        meta: { action: "search for book metadata" },
      }),
    series: (libraryId: UUID, params: { query: string; authorName?: string }) =>
      queryOptions({
        queryKey: metadataSearchKey("series", libraryId, params),
        queryFn: () => Api.searchSeriesMetadata({ ...params, libraryId }),
        meta: { action: "search for series metadata" },
      }),
  },
  metadataChapters: (libraryId: UUID, id: MetadataAgentID) =>
    queryOptions({
      queryKey: ["metadata-chapters", libraryId, id.provider, id.itemID] as const,
      queryFn: () => Api.getBookChapterMetadata({ libraryId, provider: id.provider, id: id.itemID }),
      meta: { action: "load the chapters of the match" },
    }),

  // A book's own detail already answers from its download in fetchBook.
  books: libraryResource(
    "books",
    "book",
    PAGE_SIZE,
    Api.listBooks,
    (libraryId, id: UUID) => bookDownloads.fetchBook({ libraryId, id }),
    offlineLibrary.books
  ),
  series: libraryResource(
    "series",
    "series",
    PAGE_SIZE,
    Api.listSeries,
    (libraryId, id: UUID) => Api.getSeries({ libraryId, id }),
    offlineLibrary.series
  ),
  authors: libraryResource(
    "authors",
    "author",
    PAGE_SIZE,
    Api.listAuthors,
    (libraryId, id: UUID) => Api.getAuthor({ libraryId, id }),
    offlineLibrary.authors
  ),
  narrators: libraryResource(
    "narrators",
    "narrator",
    NAME_PAGE_SIZE,
    Api.listNarrators,
    (libraryId, name: string) => Api.getNarrator({ libraryId, name: encodeURIComponent(name) }),
    offlineLibrary.narrators
  ),
  genres: libraryResource(
    "genres",
    "genre",
    NAME_PAGE_SIZE,
    Api.listGenres,
    (libraryId, name: string) => Api.getGenre({ libraryId, name: encodeURIComponent(name) }),
    offlineLibrary.genres
  ),
}

// A mutation's meta is fixed when its hook is created, so it cannot name the library the mutation touched. Invalidating
// every library's content instead costs little: only the queries of mounted pages refetch, the rest are just marked stale.
const contentKeys = [libraryContent, librarySearches] as const

export const invalidates = {
  libraryContent: contentKeys,
  playState: [...contentKeys, queries.continueListening.queryKey],
  continueListening: [queries.continueListening.queryKey],
  membership: [queries.libraries.queryKey, queries.currentUser.queryKey, queries.users.queryKey],
  sessions: [queries.sessions.queryKey],
  accessTokens: [queries.accessTokens.queryKey],
  jobSchedule: [queries.jobSchedule.queryKey],
  serverSettings: [queries.serverSettings.queryKey, queries.registration.queryKey],
}
