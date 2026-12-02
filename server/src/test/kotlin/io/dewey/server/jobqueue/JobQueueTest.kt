package io.dewey.server.jobqueue

import io.dewey.server.DeweyTest
import io.dewey.server.database.sqliteUrl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class JobQueueTest : DeweyTest() {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val opened = mutableListOf<JobQueue>()

    @AfterTest
    fun closeQueues() {
        opened.forEach { it.close() }
        scope.cancel()
    }

    private fun open(configure: JobQueueBuilder.() -> Unit) = JobQueue.open(scope, configure).also { opened += it }

    private fun queueTest(block: suspend () -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    private suspend fun JobHandle<*>.finished() = progress.last()

    private suspend fun <R> JobHandle<R>.outcomes() = assertNotNull(results())

    @Test
    fun `a job runs every task and reports the results in submit order`() =
        queueTest {
            val jobs = open { queue<Int, Int>("double", concurrency = 3, keepLast = 10) { it * 2 } }

            val job = jobs.submit<Int, Int>("double", listOf(1, 2, 3, 4))

            assertEquals(JobProgress(job.id, JobStatus.SUCCEEDED, total = 4, succeeded = 4, failed = 0), job.finished())
            assertEquals(
                listOf(2, 4, 6, 8),
                job.outcomes().map { (it as TaskOutcome.Succeeded).result },
            )
        }

    @Test
    fun `a failing task does not stop the others`() =
        queueTest {
            val jobs =
                open {
                    queue<Int, Int>("flaky", concurrency = 1, keepLast = 10) {
                        if (it == 2) error("cannot handle $it")
                        it
                    }
                }

            val job = jobs.submit<Int, Int>("flaky", listOf(1, 2, 3))

            assertEquals(
                JobProgress(job.id, JobStatus.COMPLETED_WITH_FAILURES, total = 3, succeeded = 2, failed = 1),
                job.finished(),
            )
            val outcomes = job.outcomes()
            assertEquals(TaskOutcome.Failed(outcomes[1].taskId, "cannot handle 2"), outcomes[1])
            assertEquals(listOf(1, 3), outcomes.filterIsInstance<TaskOutcome.Succeeded<Int>>().map { it.result })
        }

    @Test
    fun `a handler's own cancellation exception fails its task`() =
        queueTest {
            val jobs =
                open {
                    queue<Int, Int>("timeout", concurrency = 1, keepLast = 10) {
                        withTimeout(1.milliseconds) { delay(10.seconds) }
                        it
                    }
                }

            val job = jobs.submit<Int, Int>("timeout", listOf(1))

            assertEquals(JobStatus.COMPLETED_WITH_FAILURES, job.finished().status)
        }

    @Test
    fun `jobs of one queue run one at a time in submit order`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val started = mutableListOf<Int>()
            val jobs =
                open {
                    queue<Int, Int>("serial", concurrency = 4, keepLast = 10) {
                        synchronized(started) { started += it }
                        if (it == 0) gate.await()
                        it
                    }
                }

            val first = jobs.submit<Int, Int>("serial", listOf(0))
            val second = jobs.submit<Int, Int>("serial", listOf(1))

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
            val jobs =
                open {
                    queue<Int, Int>("blocked", concurrency = 1, keepLast = 10) {
                        gate.await()
                        it
                    }
                    queue<Int, Int>("free", concurrency = 1, keepLast = 10) { it }
                }

            val blocked = jobs.submit<Int, Int>("blocked", listOf(1))
            val free = jobs.submit<Int, Int>("free", listOf(1))

            assertEquals(JobStatus.SUCCEEDED, free.finished().status)
            gate.complete(Unit)
            assertEquals(JobStatus.SUCCEEDED, blocked.finished().status)
        }

    @Test
    fun `a queue runs at most concurrency handlers at once`() =
        queueTest {
            val running = AtomicInteger()
            val peak = AtomicInteger()
            val jobs =
                open {
                    queue<Int, Int>("capped", concurrency = 2, keepLast = 10) {
                        peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                        delay(50.milliseconds)
                        running.decrementAndGet()
                        it
                    }
                }

            val job = jobs.submit<Int, Int>("capped", (1..8).toList())

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
            assertEquals(2, peak.get())
        }

    @Test
    fun `a dedup key returns the unfinished job and is free again once it finishes`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val jobs =
                open {
                    queue<Int, Int>("dedup", concurrency = 1, keepLast = 10) {
                        gate.await()
                        it
                    }
                }

            val first = jobs.submit<Int, Int>("dedup", listOf(1), dedupKey = "album:42")
            val duplicate = jobs.submit<Int, Int>("dedup", listOf(2, 3), dedupKey = "album:42")
            assertEquals(first.id, duplicate.id)

            gate.complete(Unit)
            assertEquals(
                JobProgress(first.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                first.finished(),
            )

            val again = jobs.submit<Int, Int>("dedup", listOf(4), dedupKey = "album:42")
            assertNotEquals(first.id, again.id)
            assertEquals(JobStatus.SUCCEEDED, again.finished().status)
        }

    @Test
    fun `a job without tasks succeeds at once and does not hold up its queue`() =
        queueTest {
            val jobs = open { queue<Int, Int>("empty", concurrency = 1, keepLast = 10) { it } }

            val empty = jobs.submit<Int, Int>("empty", emptyList())
            assertEquals(
                JobProgress(empty.id, JobStatus.SUCCEEDED, total = 0, succeeded = 0, failed = 0),
                empty.finished(),
            )

            val next = jobs.submit<Int, Int>("empty", listOf(1))
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
        }

    @Test
    fun `finished jobs beyond keepLast are pruned`() =
        queueTest {
            val jobs = open { queue<Int, Int>("pruned", concurrency = 1, keepLast = 1) { it } }

            val older = jobs.submit<Int, Int>("pruned", listOf(1))
            older.finished()
            val newer = jobs.submit<Int, Int>("pruned", listOf(2))
            newer.finished()

            assertNull(jobs.getJob<Int>(older.id))
            assertEquals(
                listOf(2),
                assertNotNull(jobs.getJob<Int>(newer.id)).outcomes().map {
                    (it as TaskOutcome.Succeeded).result
                },
            )
        }

    @Test
    fun `a handle reports its job as pruned instead of as empty`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val jobs =
                open {
                    queue<Int, Int>("forgotten", concurrency = 1, keepLast = 0) {
                        gate.await()
                        it
                    }
                }

            val job = jobs.submit<Int, Int>("forgotten", listOf(1))
            val watched = scope.async(start = CoroutineStart.UNDISPATCHED) { job.progress.toList() }
            assertEquals(JobStatus.ACTIVE, job.progress.first().status)

            gate.complete(Unit)
            assertEquals(
                JobProgress(job.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                watched.await().last(),
            )
            assertNull(job.results())
            assertEquals(emptyList(), job.progress.toList())
            assertNull(jobs.getJob<Int>(job.id))
        }

    @Test
    fun `a task outcome that cannot be written is retried until the database accepts it`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val jobs =
                open {
                    queue<Int, Int>("locked", concurrency = 1, keepLast = 10) {
                        gate.await()
                        it
                    }
                }
            val job = jobs.submit<Int, Int>("locked", listOf(1))
            assertEquals(JobStatus.ACTIVE, job.progress.first().status)

            DriverManager.getConnection(sqliteUrl(config.sqliteFile)).use { lock ->
                lock.createStatement().execute("BEGIN EXCLUSIVE")
                gate.complete(Unit)
                // Outlasts the busy timeout and Exposed's own retries, so the queue's first write attempts fail
                delay(4.seconds)
                assertEquals(
                    JobProgress(job.id, JobStatus.ACTIVE, total = 1, succeeded = 0, failed = 0),
                    job.progress.first(),
                )
                lock.createStatement().execute("ROLLBACK")
            }

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
        }

    @Test
    fun `startup fails interrupted tasks and hands the queue to the next job`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val crashed =
                open {
                    queue<Int, Int>("recover", concurrency = 1, keepLast = 10) {
                        started.complete(Unit)
                        awaitCancellation()
                    }
                }
            val interrupted = crashed.submit<Int, Int>("recover", listOf(1))
            val waiting = crashed.submit<Int, Int>("recover", listOf(2))
            started.await()
            crashed.close()

            val restarted = open { queue<Int, Int>("recover", concurrency = 1, keepLast = 10) { it } }

            val recovered = assertNotNull(restarted.getJob<Int>(interrupted.id))
            assertEquals(JobStatus.COMPLETED_WITH_FAILURES, recovered.finished().status)
            assertEquals("interrupted", (recovered.outcomes().single() as TaskOutcome.Failed).error)
            assertEquals(JobStatus.SUCCEEDED, assertNotNull(restarted.getJob<Int>(waiting.id)).finished().status)
        }
}
