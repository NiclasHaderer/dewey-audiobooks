package io.dewey.server.jobqueue

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class JobQueueTest {
    private val scope = CoroutineScope(Dispatchers.Default)

    @AfterTest
    fun cancelQueues() = scope.cancel()

    private fun open(vararg queues: Queue<*, *>) = JobQueue(scope, queues.toList())

    private fun queueTest(block: suspend () -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    private suspend fun JobHandle<*>.finished() = progress.last()

    @Test
    fun `a job runs every task and reports the results in submit order`() =
        queueTest {
            val double = Queue("double", concurrency = 3, keepLast = 10) { it: Int -> it * 2 }
            val jobs = open(double)

            val job = jobs.submit(double, listOf(1, 2, 3, 4))

            assertEquals(JobProgress(job.id, JobStatus.SUCCEEDED, total = 4, succeeded = 4, failed = 0), job.finished())
            assertEquals(listOf(2, 4, 6, 8), job.results().map { (it as TaskOutcome.Succeeded).result })
        }

    @Test
    fun `a failing task does not stop the others`() =
        queueTest {
            val flaky =
                Queue("flaky", concurrency = 1, keepLast = 10) { it: Int ->
                    if (it == 2) error("cannot handle $it")
                    it
                }
            val jobs = open(flaky)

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
                Queue("timeout", concurrency = 1, keepLast = 10) { it: Int ->
                    withTimeout(1.milliseconds) { delay(10.seconds) }
                    it
                }
            val jobs = open(timeout)

            val job = jobs.submit(timeout, listOf(1))

            assertEquals(JobStatus.COMPLETED_WITH_FAILURES, job.finished().status)
        }

    @Test
    fun `jobs of one queue run one at a time in submit order`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val started = mutableListOf<Int>()
            val serial =
                Queue("serial", concurrency = 4, keepLast = 10) { it: Int ->
                    synchronized(started) { started += it }
                    if (it == 0) gate.await()
                    it
                }
            val jobs = open(serial)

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
    fun `different queues do not wait on each other`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val blockedQueue =
                Queue("blocked", concurrency = 1, keepLast = 10) { it: Int ->
                    gate.await()
                    it
                }
            val freeQueue = Queue("free", concurrency = 1, keepLast = 10) { it: Int -> it }
            val jobs = open(blockedQueue, freeQueue)

            val blocked = jobs.submit(blockedQueue, listOf(1))
            val free = jobs.submit(freeQueue, listOf(1))

            assertEquals(JobStatus.SUCCEEDED, free.finished().status)
            gate.complete(Unit)
            assertEquals(JobStatus.SUCCEEDED, blocked.finished().status)
        }

    @Test
    fun `a queue runs exactly concurrency handlers at once`() =
        queueTest {
            val running = AtomicInteger()
            val peak = AtomicInteger()
            val capped =
                Queue("capped", concurrency = 2, keepLast = 10) { it: Int ->
                    peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    delay(50.milliseconds)
                    running.decrementAndGet()
                    it
                }
            val jobs = open(capped)

            val job = jobs.submit(capped, (1..8).toList())

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
            assertEquals(2, peak.get())
        }

    @Test
    fun `a dedup key returns the unfinished job and is free again once it finishes`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val dedup =
                Queue("dedup", concurrency = 1, keepLast = 10) { it: Int ->
                    gate.await()
                    it
                }
            val jobs = open(dedup)

            val first = jobs.submit(dedup, listOf(1), dedupKey = "album:42")
            val duplicate = jobs.submit(dedup, listOf(2, 3), dedupKey = "album:42")
            assertEquals(first.id, duplicate.id)

            gate.complete(Unit)
            assertEquals(
                JobProgress(first.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                first.finished(),
            )

            val again = jobs.submit(dedup, listOf(4), dedupKey = "album:42")
            assertNotEquals(first.id, again.id)
            assertEquals(JobStatus.SUCCEEDED, again.finished().status)
        }

    @Test
    fun `a job without tasks succeeds at once and does not hold up its queue`() =
        queueTest {
            val empty = Queue("empty", concurrency = 1, keepLast = 10) { it: Int -> it }
            val jobs = open(empty)

            val nothing = jobs.submit(empty, emptyList())
            assertEquals(
                JobProgress(nothing.id, JobStatus.SUCCEEDED, total = 0, succeeded = 0, failed = 0),
                nothing.finished(),
            )

            val next = jobs.submit(empty, listOf(1))
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
        }

    @Test
    fun `finished jobs beyond keepLast can no longer be looked up, but their handles keep working`() =
        queueTest {
            val pruned = Queue("pruned", concurrency = 1, keepLast = 1) { it: Int -> it }
            val jobs = open(pruned)

            val older = jobs.submit(pruned, listOf(1))
            older.finished()
            val newer = jobs.submit(pruned, listOf(2))
            newer.finished()

            assertNull(jobs.getJob(pruned, older.id))
            assertEquals(listOf(TaskOutcome.Succeeded(1)), older.results())
            assertEquals(listOf(TaskOutcome.Succeeded(2)), assertNotNull(jobs.getJob(pruned, newer.id)).results())
        }

    @Test
    fun `a queue the job queue was not given is rejected`() =
        queueTest {
            val known = Queue("known", concurrency = 1, keepLast = 10) { it: Int -> it }
            val jobs = open(known)
            val job = jobs.submit(known, listOf(1))

            val stranger = Queue("stranger", concurrency = 1, keepLast = 10) { it: Int -> it }
            assertFailsWith<IllegalArgumentException> { jobs.submit(stranger, listOf(1)) }
            assertFailsWith<IllegalArgumentException> { jobs.getJob(stranger, job.id) }
        }
}
