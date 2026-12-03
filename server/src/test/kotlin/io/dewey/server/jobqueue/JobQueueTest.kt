package io.dewey.server.jobqueue

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class JobQueueTest {
    private val scope = CoroutineScope(Dispatchers.Default)

    @AfterTest
    fun cancelQueues() = scope.cancel()

    private val jobs = JobQueue(scope)

    private fun queueTest(block: suspend () -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    private suspend fun JobHandle<*>.finished() = progress.last()

    @Test
    fun `a job runs every task and reports the results in submit order`() =
        queueTest {
            val double = Queue("double", concurrency = 3) { it: Int -> it * 2 }

            val job = jobs.submit(double, listOf(1, 2, 3, 4))

            assertEquals(JobProgress(job.id, JobStatus.SUCCEEDED, total = 4, succeeded = 4, failed = 0), job.finished())
            assertEquals(listOf(2, 4, 6, 8), job.results().map { (it as TaskOutcome.Succeeded).result })
        }

    @Test
    fun `a failing task does not stop the others`() =
        queueTest {
            val flaky =
                Queue("flaky", concurrency = 1) { it: Int ->
                    if (it == 2) error("cannot handle $it")
                    it
                }

            val job = jobs.submit(flaky, listOf(1, 2, 3))

            assertEquals(
                JobProgress(job.id, JobStatus.COMPLETED_WITH_FAILURES, total = 3, succeeded = 2, failed = 1),
                job.finished(),
            )
            val outcomes = job.results()
            assertEquals("cannot handle 2", (outcomes[1] as TaskOutcome.Failed).error.message)
            assertEquals(listOf(1, 3), outcomes.filterIsInstance<TaskOutcome.Succeeded<Int>>().map { it.result })
        }

    @Test
    fun `a handler's own cancellation exception fails its task`() =
        queueTest {
            val timeout =
                Queue("timeout", concurrency = 1) { it: Int ->
                    withTimeout(1.milliseconds) { delay(10.seconds) }
                    it
                }

            val job = jobs.submit(timeout, listOf(1))

            assertEquals(JobStatus.COMPLETED_WITH_FAILURES, job.finished().status)
        }

    @Test
    fun `jobs of one queue run one at a time in submit order`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val started = mutableListOf<Int>()
            val serial =
                Queue("serial", concurrency = 4) { it: Int ->
                    synchronized(started) { started += it }
                    if (it == 0) gate.await()
                    it
                }

            val first = jobs.submit(serial, listOf(0))
            val second = jobs.submit(serial, listOf(1))

            assertEquals(
                JobProgress(second.id, JobStatus.WAITING, total = 1, succeeded = 0, failed = 0),
                second.progress.first(),
            )
            delay(200.milliseconds)
            assertEquals(listOf(0), synchronized(started) { started.toList() })

            gate.complete(Unit)
            assertEquals(JobStatus.SUCCEEDED, second.finished().status)
            assertEquals(JobStatus.SUCCEEDED, first.finished().status)
            assertEquals(listOf(0, 1), synchronized(started) { started.toList() })
        }

    @Test
    fun `a queue runs exactly concurrency handlers at once`() =
        queueTest {
            val running = AtomicInteger()
            val peak = AtomicInteger()
            val capped =
                Queue("capped", concurrency = 2) { it: Int ->
                    peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    delay(50.milliseconds)
                    running.decrementAndGet()
                    it
                }

            val job = jobs.submit(capped, (1..8).toList())

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
            assertEquals(2, peak.get())
        }

    @Test
    fun `a dedup key returns the waiting job, but not one that already runs`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val dedup =
                Queue("dedup", concurrency = 1) { it: Int ->
                    gate.await()
                    it
                }

            val running = jobs.submit(dedup, listOf(1), dedupKey = "album:42")
            val waiting = jobs.submit(dedup, listOf(2), dedupKey = "album:42")
            val duplicate = jobs.submit(dedup, listOf(3, 4), dedupKey = "album:42")
            assertNotEquals(running.id, waiting.id)
            assertEquals(waiting.id, duplicate.id)

            gate.complete(Unit)
            assertEquals(
                JobProgress(waiting.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                waiting.finished(),
            )
            assertEquals(JobStatus.SUCCEEDED, running.finished().status)
        }

    @Test
    fun `a job without tasks succeeds at once and does not hold up its queue`() =
        queueTest {
            val empty = Queue("empty", concurrency = 1) { it: Int -> it }

            val nothing = jobs.submit(empty, emptyList())
            assertEquals(
                JobProgress(nothing.id, JobStatus.SUCCEEDED, total = 0, succeeded = 0, failed = 0),
                nothing.finished(),
            )

            val next = jobs.submit(empty, listOf(1))
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
        }

    @Test
    fun `requests sent while a batch runs are merged into the next one without duplicates`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val handled = CopyOnWriteArrayList<Int>()
            val gated =
                Queue("gated", concurrency = 1) { it: Int ->
                    if (it == 0) {
                        started.complete(Unit)
                        gate.await()
                    }
                    handled += it
                }
            val requests = jobs.batching(gated, toTask = { it: Int -> it })

            requests.send(0)
            started.await()
            listOf(1, 2, 1).forEach { requests.send(it) }
            gate.complete(Unit)

            while (handled.size < 3) delay(10.milliseconds)
            delay(100.milliseconds)
            assertEquals(listOf(0, 1, 2), handled)
        }

    @Test
    fun `stopping returns while a handler is still suspended`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val stuck =
                Queue("stuck", concurrency = 1) { _: Int ->
                    started.complete(Unit)
                    awaitCancellation()
                }

            jobs.submit(stuck, listOf(1))
            started.await()

            jobs.stop()
        }
}
