package io.dewey.metadata

import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class MetadataHttpClientTest {
    @Test
    fun `a failed request means that the provider is unavailable`() {
        val failure =
            assertFailsWith<MetadataProviderUnavailableException> {
                runBlocking { MetadataHttpClient("Audible").fetch(Url("http://127.0.0.1/")) { it } }
            }

        assertEquals("Audible request to http://127.0.0.1/ failed: host has no public address", failure.message)
    }

    @Test
    fun `summaries become text, however many brackets and spaces they have`() {
        assertEquals("One two\nthree", htmlToText("<p>One <b>two</b>  </p> <i>three</i>"))

        for (unit in listOf("<", " ", "<br ")) {
            val took = measureTime { htmlToText("a" + unit.repeat(100_000) + "a") }
            assertTrue(took < 2.seconds, "'$unit' took $took")
        }
    }
}
