package io.dewey.metadata

import io.dewey.metadata.responses.MetadataRegion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An author or a series costs a lookup per result, so what matters is how many of them a caller has to pay for.
 */
class SearchBasedMetadataAgentTest {
    private fun agentFor(vararg hits: String) = FakeMetadataAgent(hits = hits.map { searchHit(it) })

    @Test
    fun `nothing is requested before the flow is collected`() =
        runBlocking {
            val provider = agentFor("a", "b")

            provider.getBookByName("a", MetadataRegion.US)

            assertEquals(0, provider.searchCalls.get())
            assertEquals(emptyList(), provider.bookLookups)
        }

    @Test
    fun `the books of a search are not looked up again`() =
        runBlocking {
            val provider = agentFor("Moby Dick", "Dick", "Moby Dick and Friends", "Dick")

            val books = provider.getBookByName("Moby Dick", MetadataRegion.US).toList()

            assertEquals(listOf("Moby Dick", "Dick", "Moby Dick and Friends"), books.map { it.id.itemID })
            assertEquals(1, provider.searchCalls.get())
            assertEquals(emptyList(), provider.bookLookups)
        }

    @Test
    fun `the best author is the only one looked up`() =
        runBlocking {
            val provider =
                FakeMetadataAgent(hits = listOf(searchHit("book", authors = listOf("Twain", "Warner", "Paine"))))

            assertEquals(
                "Twain",
                provider
                    .getAuthorByName("Twain", MetadataRegion.US)
                    .first()
                    .id.itemID,
            )
            assertEquals(listOf("Twain@US"), provider.authorLookups)
        }

    @Test
    fun `an author shared by several hits is only looked up once`() =
        runBlocking {
            val provider =
                FakeMetadataAgent(
                    hits =
                        listOf(
                            searchHit("book-1", authors = listOf("Twain")),
                            searchHit("book-2", authors = listOf("Twain")),
                        ),
                )

            val authors = provider.getAuthorByName("Twain", MetadataRegion.US).toList()

            assertEquals(listOf("Twain"), authors.map { it.id.itemID })
            assertEquals(listOf("Twain@US"), provider.authorLookups)
        }

    @Test
    fun `the series of the hits are resolved, not the hits themselves`() =
        runBlocking {
            val provider =
                FakeMetadataAgent(hits = listOf(searchHit("book-1", series = listOf("Discworld"))))

            val series = provider.getSeriesByName("Discworld", MetadataRegion.US).toList()

            assertEquals(listOf("Discworld"), series.map { it.id.itemID })
            assertEquals(listOf("Discworld@US"), provider.seriesLookups)
            assertEquals(emptyList(), provider.bookLookups)
        }

    @Test
    fun `keywords and the author narrow the search down alongside the title`() =
        runBlocking {
            val provider = agentFor("apple")

            provider.getBookByName("apple", MetadataRegion.US, keywords = "fruit", authorName = "Twain").toList()

            assertEquals(
                listOf(SearchQuery(keywords = "fruit", title = "apple", author = "Twain")),
                provider.searchQueries,
            )
        }

    @Test
    fun `the title is what the hits are ranked against, not the order they arrived in`() =
        runBlocking {
            val provider = agentFor("zebra", "apple")

            val books = provider.getBookByName("apple", MetadataRegion.US).toList()

            assertEquals(listOf("apple", "zebra"), books.map { it.id.itemID })
        }
}
