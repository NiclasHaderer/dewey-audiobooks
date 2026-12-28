package io.dewey.metadata

import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MetadataHttpClientTest {
    @Test
    fun `a failed request means that the provider is unavailable`() {
        val failure =
            assertFailsWith<MetadataProviderUnavailableException> {
                runBlocking { MetadataHttpClient("Audible").fetch(Url("http://127.0.0.1/")) { it } }
            }

        assertEquals("Audible request to http://127.0.0.1/ failed: host has no public address", failure.message)
    }
}
