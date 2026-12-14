package io.dewey.server.config

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class DeweyConfigTest {
    @Test
    fun `environment variables set multi word options`() {
        val dataDir = Files.createTempDirectory("dewey-config")
        val config =
            DeweyConfig.load(
                mapOf(
                    "DEWEY_DATA_DIR" to dataDir.toString(),
                    "DEWEY_PORT" to "9000",
                    "DEWEY_ALLOW_NEW_SIGNUPS" to "false",
                    "DEWEY_CONTINUE_LISTENING_WEEKS" to "3",
                ),
            )

        assertEquals(dataDir, config.dataDir)
        assertEquals(9000, config.port)
        assertEquals(false, config.allowNewSignups)
        assertEquals(3, config.continueListeningWeeks)
    }
}
