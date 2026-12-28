package io.dewey.metadata

import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class RequestThrottleTest {
    @Test
    fun `requests start in the order they arrive, a few in each window`() =
        runBlocking {
            val throttle = RequestThrottle(ThrottleConfig(requests = 2, window = Duration.ofMillis(100)))
            val started = mutableListOf<Int>()

            val took =
                measureTime {
                    List(10) { index ->
                        delay(1)
                        launch {
                            throttle.awaitSlot()
                            started += index
                        }
                    }.joinAll()
                }

            assertEquals((0..9).toList(), started)
            assertTrue(took >= 390.milliseconds, "10 requests took only $took")
        }
}
