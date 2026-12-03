package io.dewey.server.jobqueue

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    fun `an empty open job completed while waiting gives up its place`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val gated =
                Queue("gated", concurrency = 1) { it: Int ->
                    if (it == 0) gate.await()
                    it
                }

            val first = jobs.submit(gated, listOf(0))
            val empty = jobs.open(gated)
            val last = jobs.submit(gated, listOf(1))
            empty.complete()
            assertEquals(JobStatus.SUCCEEDED, empty.handle.finished().status)

            gate.complete(Unit)
            assertEquals(JobStatus.SUCCEEDED, last.finished().status)
            assertEquals(JobStatus.SUCCEEDED, first.finished().status)
        }

    @Test
    fun `adding to an open job fails once its queue is cancelled`() =
        queueTest {
            val echo = Queue("echo", concurrency = 1) { it: Int -> it }
            val job = jobs.open(echo)

            scope.cancel()

            assertFailsWith<CancellationException> { job.add(1) }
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
    fun `an open job runs tasks as they are added and finishes only once completed`() =
        queueTest {
            val ran = Channel<Int>(Channel.UNLIMITED)
            val echo =
                Queue("echo", concurrency = 2) { it: Int ->
                    ran.send(it)
                    it
                }

            val job = jobs.open(echo)
            job.add(1)
            assertEquals(1, ran.receive())
            job.add(2)
            assertEquals(2, ran.receive())
            assertEquals(
                JobProgress(job.handle.id, JobStatus.ACTIVE, total = 2, succeeded = 2, failed = 0),
                job.handle.progress.first { it.succeeded == 2 },
            )

            job.complete()
            assertEquals(JobStatus.SUCCEEDED, job.handle.finished().status)
            assertEquals(listOf(1, 2), job.handle.results().map { (it as TaskOutcome.Succeeded).result })
        }

    @Test
    fun `an open job holds its queue until it is completed, even without tasks`() =
        queueTest {
            val echo = Queue("echo", concurrency = 1) { it: Int -> it }

            val holding = jobs.open(echo)
            val next = jobs.submit(echo, listOf(1))
            delay(200.milliseconds)
            assertEquals(JobStatus.WAITING, next.progress.first().status)

            holding.complete()
            assertEquals(JobStatus.SUCCEEDED, holding.handle.finished().status)
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
        }

    @Test
    fun `tasks added to a waiting open job run once it is active`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val gated =
                Queue("gated", concurrency = 1) { it: Int ->
                    if (it == 0) gate.await()
                    it
                }

            val first = jobs.submit(gated, listOf(0))
            val second = jobs.open(gated)
            second.add(1)
            second.complete()
            assertEquals(
                JobStatus.WAITING,
                second.handle.progress
                    .first()
                    .status,
            )

            gate.complete(Unit)
            assertEquals(listOf(TaskOutcome.Succeeded(1)), second.handle.also { it.finished() }.results())
            assertEquals(JobStatus.SUCCEEDED, first.finished().status)
        }

    @Test
    fun `cancelling the scope stops workers whose handlers block`() =
        queueTest {
            val started = AtomicInteger()
            val blocking =
                Queue("blocking", concurrency = 1) { it: Int ->
                    started.incrementAndGet()
                    Thread.sleep(20)
                    it
                }

            jobs.submit(blocking, (1..100).toList())
            while (started.get() == 0) delay(1.milliseconds)
            scope.cancel()
            delay(100.milliseconds)
            val afterCancel = started.get()
            delay(200.milliseconds)

            assertEquals(afterCancel, started.get(), "a worker kept claiming tasks after its scope was cancelled")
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
            val requests = jobs.batching(gated)

            requests.send(0)
            started.await()
            listOf(1, 2, 1).forEach { requests.send(it) }
            gate.complete(Unit)

            while (handled.size < 3) delay(10.milliseconds)
            delay(100.milliseconds)
            assertEquals(listOf(0, 1, 2), handled)
        }

    @Test
    fun `cancelling the scope returns while a handler is still suspended`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val stuck =
                Queue("stuck", concurrency = 1) { _: Int ->
                    started.complete(Unit)
                    awaitCancellation()
                }

            jobs.submit(stuck, listOf(1))
            started.await()

            scope.coroutineContext.job.cancelAndJoin()
        }
}
