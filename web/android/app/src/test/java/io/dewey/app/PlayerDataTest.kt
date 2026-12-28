package io.dewey.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerDataTest {
    @Test
    fun `the page is told that no sleep timer runs`() {
        val snapshot = BookPlayer.Snapshot(1_000, true, false, 1f, 1.25f, null, false)

        assertEquals(
            """{"snapshot":{"positionMs":1000,"paused":true,"loading":false,"volume":1.0,"speed":1.25,""" +
                """"asleepAt":null,"asleepAfterChapter":false}}""",
            appJson.encodeToString(BookPlayer.Change(snapshot)),
        )
    }
}
