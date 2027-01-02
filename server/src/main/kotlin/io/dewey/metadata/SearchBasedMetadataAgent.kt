package io.dewey.metadata

import io.dewey.metadata.responses.MetadataAuthor
import io.dewey.metadata.responses.MetadataBook
import io.dewey.metadata.responses.MetadataLanguage
import io.dewey.metadata.responses.MetadataRegion
import io.dewey.metadata.responses.MetadataSearchCount
import io.dewey.metadata.responses.MetadataSeries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import me.xdrop.fuzzywuzzy.FuzzySearch

abstract class SearchBasedMetadataAgent : MetadataAgent {
    /** The hits are complete, so a book does not have to be looked up again. */
    abstract suspend fun search(
        region: MetadataRegion,
        keywords: String? = null,
        title: String? = null,
        author: String? = null,
        narrator: String? = null,
        language: MetadataLanguage? = null,
        pageSize: MetadataSearchCount? = null,
    ): List<MetadataBook>

    override fun getAuthorByName(
        authorName: String,
        region: MetadataRegion,
        language: MetadataLanguage?,
    ): Flow<MetadataAuthor> =
        flow {
            val hits = search(region = region, author = authorName, language = language)
            val authorIds =
                FuzzySearch
                    .extractSorted(authorName, hits) { hit -> hit.authors?.joinToString(", ") { it.name ?: "" } ?: "" }
                    .flatMap { it.referent.authors ?: emptyList() }
                    .map { it.id.itemID }
                    .distinct()

            emitAll(authorIds.asFlow().mapNotNull { getAuthorByID(providerId = name, authorId = it, region = region) })
        }

    override fun getBookByName(
        bookName: String,
        region: MetadataRegion,
        keywords: String?,
        authorName: String?,
        narrator: String?,
        language: MetadataLanguage?,
    ): Flow<MetadataBook> =
        flow {
            // The narrator is deliberately not part of the query: the providers filter on it, which would drop every
            // edition when a book is tagged with a narrator they spell differently
            val hits =
                search(region = region, keywords = keywords, title = bookName, author = authorName, language = language)
            val books =
                FuzzySearch
                    .extractSorted(bookName, hits) { it.title ?: "" }
                    .map { it.referent }
                    .narratorFirst(narrator) { it.narrators }
                    .distinctBy { it.id.itemID }

            emitAll(books.asFlow())
        }

    override fun getSeriesByName(
        seriesName: String,
        region: MetadataRegion,
        authorName: String?,
        language: MetadataLanguage?,
    ): Flow<MetadataSeries> =
        flow {
            val hits =
                search(region = region, keywords = seriesName, author = authorName, language = language)
                    .flatMap { it.series }
            val seriesIds =
                FuzzySearch
                    .extractSorted(seriesName, hits) { it.title ?: "" }
                    .map { it.referent.id.itemID }
                    .distinct()

            emitAll(seriesIds.asFlow().mapNotNull { getSeriesByID(providerId = name, seriesId = it, region = region) })
        }
}
