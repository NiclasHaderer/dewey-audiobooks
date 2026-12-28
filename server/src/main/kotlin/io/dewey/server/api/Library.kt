package io.dewey.server.api

import io.dewey.models.Library
import io.dewey.models.LibrarySearchResult
import io.dewey.models.PaginatedResponse
import io.dewey.openapi.ktor.delete
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.get
import io.dewey.openapi.ktor.patch
import io.dewey.openapi.ktor.post
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.repositories.LibraryRepository
import io.dewey.server.repositories.Repository
import io.dewey.server.repositories.SearchRepository
import io.ktor.server.routing.Routing
import io.ktor.server.routing.RoutingContext
import org.koin.ktor.ext.inject
import kotlin.uuid.Uuid

// Every book, author and series is compared with the query, which takes longer the longer it is
private const val MAX_SEARCH_LENGTH = 100

fun Routing.libraryRouting() {
    val libraryRepository by inject<LibraryRepository>()

    get<Api.Libraries, List<Library>> {
        val allowed = deweyPrincipal().readableLibraries
        libraryRepository.getAll().filter { it.id in allowed }.map { redactFolders(it) }
    }

    get<Api.Libraries.Id, Library> { (id) -> redactFolders(libraryRepository.get(id)) }

    patch<Api.Libraries.Id, PartialUpdateLibrary, Library> { (id), patchLibrary ->
        libraryRepository.modify(id, patchLibrary)
    }

    post<Api.Libraries, UpdateLibrary, Library> { _, postLibrary ->
        libraryRepository.create(postLibrary)
    }

    delete<Api.Libraries.Id, Unit, Unit> { (id), _ ->
        libraryRepository.delete(id)
    }

    get<Api.Libraries.Search, LibrarySearchResult> {
        val query =
            it.query ?: throw ErrorResponse.notImplemented(
                "This is still under construction. Currently only the parameter 'query' is supported",
            )
        if (query.length > MAX_SEARCH_LENGTH) {
            throw ErrorResponse.userError("Search for at most $MAX_SEARCH_LENGTH characters, not ${query.length}")
        }

        SearchRepository.everywhere(query, deweyPrincipal())
    }
}

fun <T> Repository<*, T, *, *>.page(
    userId: Uuid,
    libraryIds: Collection<Uuid>,
    params: ListParams,
): PaginatedResponse<T> =
    PaginatedResponse(
        items =
            getAll(
                userId = userId,
                libraryIds = libraryIds,
                order = params.order.toSortOrder(),
                limit = params.limit,
                offset = params.offset,
                showInvisible = params.showInvisible,
                sort = params.sort,
            ),
        total = total(libraryIds, params.showInvisible),
        limit = params.limit,
        offset = params.offset,
    )

private fun RoutingContext.redactFolders(library: Library): Library =
    if (deweyPrincipal().permissions.isAdmin) library else library.copy(folders = emptyList())
