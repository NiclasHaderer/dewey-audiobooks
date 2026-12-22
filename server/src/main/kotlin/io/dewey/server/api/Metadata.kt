package io.dewey.server.api

import io.dewey.metadata.MetadataAgent
import io.dewey.metadata.MetadataAgents
import io.dewey.metadata.responses.MetadataAuthor
import io.dewey.metadata.responses.MetadataBook
import io.dewey.metadata.responses.MetadataChapters
import io.dewey.metadata.responses.MetadataLanguage
import io.dewey.metadata.responses.MetadataRegion
import io.dewey.metadata.responses.MetadataSeries
import io.dewey.metadata.toResultCount
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.openapi.ktor.get
import io.dewey.server.plugins.auth.deweyPrincipal
import io.dewey.server.repositories.LibraryRepository
import io.ktor.server.routing.Routing
import io.ktor.server.routing.RoutingContext
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.JsonPrimitive
import org.koin.ktor.ext.inject
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

private const val DEFAULT_SEARCH_RESULTS = 20
private const val MAX_SEARCH_RESULTS = 100

// All users share the few requests a provider allows, so nobody gets to fill the queue alone
private const val MAX_LOOKUPS_PER_USER = 10

fun Routing.metadataRouting() {
    val metadataAgents by inject<MetadataAgents>()
    val libraryRepository by inject<LibraryRepository>()

    val lookups = ConcurrentHashMap<Uuid, Int>()

    suspend fun <T> RoutingContext.lookup(
        libraryId: Uuid,
        block: suspend (LibraryAgent) -> T,
    ): T {
        val userId = deweyPrincipal().userId
        val running = lookups.merge(userId, 1, Int::plus)!!
        try {
            if (running > MAX_LOOKUPS_PER_USER) throw ErrorResponse.tooManyRequests("Too many metadata lookups at once")
            val library = libraryRepository.raw(libraryId)
            return block(LibraryAgent(metadataAgents.forLibrary(library), library.region, library.language))
        } finally {
            lookups.computeIfPresent(userId) { _, count -> (count - 1).takeIf { it > 0 } }
        }
    }

    get<Api.Libraries.Id.Metadata.Author.Id, MetadataAuthor> { route ->
        lookup(route.libraryId) { (metadataAgent, region) ->
            metadataAgent.getAuthorByID(providerId = route.provider, authorId = route.id, region = region)
                ?: throw ErrorResponse.notFound("Author", route.id, JsonPrimitive("Provider ${route.provider}"))
        }
    }

    get<Api.Libraries.Id.Metadata.Author.Search, List<MetadataAuthor>> { route ->
        lookup(route.libraryId) { (metadataAgent, region, language) ->
            metadataAgent.getAuthorByName(authorName = route.query, region = region, language = language).toList()
        }
    }

    get<Api.Libraries.Id.Metadata.Book.Id, MetadataBook> { route ->
        lookup(route.libraryId) { (metadataAgent, region) ->
            metadataAgent.getBookByID(providerId = route.provider, region = region, bookId = route.id)
                ?: throw ErrorResponse.notFound("Book", route.id, JsonPrimitive("Provider ${route.provider}"))
        }
    }

    get<Api.Libraries.Id.Metadata.Book.Id.Chapters, MetadataChapters> { route ->
        lookup(route.libraryId) { (metadataAgent, region) ->
            metadataAgent.getBookChapters(providerId = route.provider, bookId = route.id, region = region)
                ?: throw ErrorResponse
                    .notFound("Chapters of book", route.id, JsonPrimitive("Provider ${route.provider}"))
        }
    }

    get<Api.Libraries.Id.Metadata.Book.Search, List<MetadataBook>> { route ->
        lookup(route.libraryId) { (metadataAgent, region, language) ->
            metadataAgent
                .getBookByName(
                    bookName = route.query,
                    region = region,
                    keywords = route.keywords,
                    authorName = route.authorName,
                    narrator = route.narrator,
                    // An explicit language narrows the search further than the library default does
                    language = route.language ?: language,
                ).take(route.pageSize?.toResultCount(MAX_SEARCH_RESULTS) ?: DEFAULT_SEARCH_RESULTS)
                .toList()
        }
    }

    get<Api.Libraries.Id.Metadata.Series.Id, MetadataSeries> { route ->
        lookup(route.libraryId) { (metadataAgent, region) ->
            metadataAgent.getSeriesByID(providerId = route.provider, region = region, seriesId = route.id)
                ?: throw ErrorResponse.notFound("Series", route.id, JsonPrimitive("Provider ${route.provider}"))
        }
    }
    get<Api.Libraries.Id.Metadata.Series.Search, List<MetadataSeries>> { route ->
        lookup(route.libraryId) { (metadataAgent, region, language) ->
            metadataAgent
                .getSeriesByName(
                    seriesName = route.query,
                    region = region,
                    authorName = route.authorName,
                    language = language,
                ).toList()
        }
    }
}

private data class LibraryAgent(
    val agent: MetadataAgent,
    val region: MetadataRegion,
    val language: MetadataLanguage,
)
