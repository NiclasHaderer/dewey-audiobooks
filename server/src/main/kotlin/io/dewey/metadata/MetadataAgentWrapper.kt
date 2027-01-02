package io.dewey.metadata

import io.dewey.metadata.responses.MetadataAgentID
import io.dewey.metadata.responses.MetadataAuthor
import io.dewey.metadata.responses.MetadataBook
import io.dewey.metadata.responses.MetadataChapters
import io.dewey.metadata.responses.MetadataLanguage
import io.dewey.metadata.responses.MetadataRegion
import io.dewey.metadata.responses.MetadataSeries
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach

private val log = logger {}

class MetadataAgentWrapper(
    private val agentList: List<MetadataAgent>,
    private val combineFields: Boolean = false,
) : MetadataAgent {
    override val name = agentList.joinToString(", ") { it.name }
    override val supportedRegions: List<MetadataRegion>
        get() = agentList.flatMap { it.supportedRegions }.distinct()

    private val agentsByName by lazy { agentList.associateBy { it.name } }

    override suspend fun getAuthorByID(
        providerId: String,
        authorId: String,
        region: MetadataRegion,
    ): MetadataAuthor? = agent(providerId)?.getAuthorByID(providerId = providerId, authorId = authorId, region = region)

    override suspend fun getBookByID(
        providerId: String,
        bookId: String,
        region: MetadataRegion,
    ): MetadataBook? = agent(providerId)?.getBookByID(providerId = providerId, bookId = bookId, region = region)

    override suspend fun getBookChapters(
        providerId: String,
        bookId: String,
        region: MetadataRegion,
    ): MetadataChapters? = agent(providerId)?.getBookChapters(providerId = providerId, bookId = bookId, region = region)

    override suspend fun getSeriesByID(
        providerId: String,
        seriesId: String,
        region: MetadataRegion,
    ): MetadataSeries? = agent(providerId)?.getSeriesByID(providerId = providerId, seriesId = seriesId, region = region)

    override fun getAuthorByName(
        authorName: String,
        region: MetadataRegion,
        language: MetadataLanguage?,
    ): Flow<MetadataAuthor> =
        fromEachAgent { it.getAuthorByName(authorName = authorName, region = region, language = language) }

    override fun getBookByName(
        bookName: String,
        region: MetadataRegion,
        keywords: String?,
        authorName: String?,
        narrator: String?,
        language: MetadataLanguage?,
    ): Flow<MetadataBook> =
        fromEachAgent {
            it.getBookByName(
                bookName = bookName,
                region = region,
                keywords = keywords,
                authorName = authorName,
                narrator = narrator,
                language = language,
            )
        }

    override fun getSeriesByName(
        seriesName: String,
        region: MetadataRegion,
        authorName: String?,
        language: MetadataLanguage?,
    ): Flow<MetadataSeries> =
        fromEachAgent {
            it.getSeriesByName(seriesName = seriesName, region = region, authorName = authorName, language = language)
        }

    suspend fun bestAuthorMatch(
        authorName: String,
        region: MetadataRegion,
        language: MetadataLanguage?,
        known: MetadataAgentID? = null,
    ): MetadataAuthor? =
        bestMatch(
            MetadataAuthor::fillFrom,
            known,
            lookup = { agent, id -> agent.getAuthorByID(providerId = agent.name, authorId = id, region = region) },
        ) {
            it.getAuthorByName(authorName = authorName, region = region, language = language)
        }

    suspend fun bestBookMatch(
        bookName: String,
        region: MetadataRegion,
        keywords: String? = null,
        authorName: String? = null,
        narrator: String? = null,
        language: MetadataLanguage? = null,
        asin: String? = null,
        known: MetadataAgentID? = null,
    ): MetadataBook? =
        bestMatch(
            MetadataBook::fillFrom,
            known,
            lookup = { agent, id -> agent.getBookByID(providerId = agent.name, bookId = id, region = region) },
            accept = { it.isWrittenBy(authorName) },
            direct = { agent -> asin?.let { agent.getBookByAsin(it, region) } },
        ) {
            it.getBookByName(
                bookName = bookName,
                region = region,
                keywords = keywords,
                authorName = authorName,
                narrator = narrator,
                language = language,
            )
        }

    suspend fun bestSeriesMatch(
        seriesName: String,
        region: MetadataRegion,
        authorName: String?,
        language: MetadataLanguage?,
        known: MetadataAgentID? = null,
    ): MetadataSeries? =
        bestMatch(
            MetadataSeries::fillFrom,
            known,
            lookup = { agent, id -> agent.getSeriesByID(providerId = agent.name, seriesId = id, region = region) },
        ) {
            it.getSeriesByName(seriesName = seriesName, region = region, authorName = authorName, language = language)
        }

    /** The agent of the [known] match goes first, or an agent before it could replace that match with a search hit. */
    private suspend fun <T : Any> bestMatch(
        fill: (T, T) -> T,
        known: MetadataAgentID?,
        lookup: suspend (MetadataAgent, String) -> T?,
        accept: (T) -> Boolean = { true },
        direct: suspend (MetadataAgent) -> T? = { null },
        query: (MetadataAgent) -> Flow<T>,
    ): T? {
        var best: T? = null
        for (agent in agentList.sortedByDescending { it.name == known?.provider }) {
            // An identifier names the item, so its hit is not second-guessed like a search hit is
            val candidate =
                direct(agent)
                    ?: known?.takeIf { it.provider == agent.name }?.let { lookup(agent, it.itemID) }
                    ?: query(agent).firstOrNull(accept)
                    ?: continue
            if (!combineFields) return candidate
            best = best?.let { fill(it, candidate) } ?: candidate
        }
        return best
    }

    /**
     * Every agent hands out its results best match first, so they are concatenated instead of ranked again: ranking
     * across agents would mean resolving every result of every agent before the first one can be handed out.
     * An unavailable agent only fails the query if no other one has a result.
     */
    private fun <T> fromEachAgent(query: (MetadataAgent) -> Flow<T>): Flow<T> =
        flow {
            var hasResult = false
            var failure: MetadataProviderUnavailableException? = null
            agentList.forEach { agent ->
                val results =
                    query(agent)
                        .onEach { hasResult = true }
                        .catch {
                            failure = it as? MetadataProviderUnavailableException ?: throw it
                            log.warn { "Searching without ${agent.name}: ${it.message}" }
                        }
                emitAll(results)
            }
            if (!hasResult) failure?.let { throw it }
        }

    private fun agent(providerId: String): MetadataAgent? {
        val agent = agentsByName[providerId]
        if (agent == null) {
            log.warn { "No metadata agent named '$providerId' (available: ${agentsByName.keys})" }
        }
        return agent
    }
}

// Not every agent can search by author: AudiobookDB only searches titles, so its best hit for a common title is
// whichever book it ranks first. A candidate that names no author is rejected as well, it cannot be told apart.
private fun MetadataBook.isWrittenBy(authorName: String?): Boolean =
    authorName.isNullOrBlank() ||
        authors.orEmpty().any { isSameName(authorName, it.name ?: "") }

private fun MetadataAuthor.fillFrom(other: MetadataAuthor): MetadataAuthor =
    MetadataAuthor(
        id = id,
        name = name ?: other.name,
        link = link.ifBlank { other.link },
        imageURL = imageURL ?: other.imageURL,
        biography = biography ?: other.biography,
        website = website ?: other.website,
        bornIn = bornIn ?: other.bornIn,
        birthDate = birthDate ?: other.birthDate,
        deathDate = deathDate ?: other.deathDate,
    )

private fun MetadataBook.fillFrom(other: MetadataBook): MetadataBook =
    MetadataBook(
        id = id,
        title = title ?: other.title,
        link = link ?: other.link,
        authors = authors?.ifEmpty { null } ?: other.authors,
        series = series.ifEmpty { other.series },
        releaseDate = releaseDate ?: other.releaseDate,
        coverURL = coverURL ?: other.coverURL,
        description = description ?: other.description,
        narrators = narrators.ifEmpty { other.narrators },
        providerRating = providerRating ?: other.providerRating,
        publisher = publisher ?: other.publisher,
        language = language ?: other.language,
        isbn = isbn ?: other.isbn,
        asin = asin ?: other.asin,
    )

private fun MetadataSeries.fillFrom(other: MetadataSeries): MetadataSeries =
    MetadataSeries(
        id = id,
        title = title ?: other.title,
        authors = authors?.ifEmpty { null } ?: other.authors,
        link = link.ifBlank { other.link },
        coverURL = coverURL ?: other.coverURL,
        description = description ?: other.description,
        totalBooks = totalBooks ?: other.totalBooks,
        primaryWorks = primaryWorks ?: other.primaryWorks,
        books = books?.ifEmpty { null } ?: other.books,
    )
