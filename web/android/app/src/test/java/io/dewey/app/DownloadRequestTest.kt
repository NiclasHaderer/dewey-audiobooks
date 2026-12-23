package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DownloadRequestTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `reads the request of an app version that stored more fields`() {
        File(dir, BookFolders.REQUEST).writeText(
            """{"title":"Dune","record":"{}","files":[{"name":"1","url":"http://a/1","size":5}],"authorization":"Bearer x"}""",
        )
        assertEquals(
            BookFolders.DownloadRequest("Dune", "{}", listOf(BookFolders.DownloadFile("1", "http://a/1", 5))),
            BookFolders.readRequest(dir),
        )
    }
}
