package io.dewey.server.jobqueue

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val SCAN = JobKind.Scan(Uuid.random(), reanalyze = false, ScanReason.REQUESTED)
private val FILE_CHANGES = JobKind.FileChanges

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

            val job = jobs.submit(SCAN, double, listOf(1, 2, 3, 4))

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

            val job = jobs.submit(SCAN, flaky, listOf(1, 2, 3))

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

            val job = jobs.submit(SCAN, timeout, listOf(1))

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

            val first = jobs.submit(SCAN, serial, listOf(0))
            val second = jobs.submit(SCAN, serial, listOf(1))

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

            val job = jobs.submit(SCAN, capped, (1..8).toList())

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
            assertEquals(2, peak.get())
        }

    @Test
    fun `dedup returns a waiting job of the same work, whatever its reason, but not one that already runs`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val dedup =
                Queue("dedup", concurrency = 1) { it: Int ->
                    gate.await()
                    it
                }
            val again = SCAN.copy(reason = ScanReason.SCHEDULE)

            val running = jobs.run(SCAN, dedup, dedup = true) { add(1) }
            running.progress.first { it.status == JobStatus.ACTIVE }
            val waiting = jobs.run(again, dedup, dedup = true) { add(2) }
            val duplicate = jobs.run(SCAN, dedup, dedup = true) { add(3) }
            val other = jobs.run(SCAN.copy(reanalyze = true), dedup, dedup = true) { add(4) }
            assertNotEquals(running.id, waiting.id)
            assertEquals(waiting.id, duplicate.id)
            assertNotEquals(waiting.id, other.id)

            gate.complete(Unit)
            assertEquals(
                JobProgress(waiting.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                waiting.finished(),
            )
            assertEquals(JobStatus.SUCCEEDED, other.finished().status)
        }

    @Test
    fun `work that keeps adding tasks stops once its queue is cancelled`() =
        queueTest {
            val echo = Queue("echo", concurrency = 1) { it: Int -> it }
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Throwable>()
            jobs.run(SCAN, echo) {
                started.complete(Unit)
                try {
                    while (true) {
                        add(1)
                        Thread.sleep(1)
                    }
                } catch (e: Throwable) {
                    stopped.complete(e)
                    throw e
                }
            }
            started.await()

            scope.cancel()

            assertIs<CancellationException>(stopped.await())
        }

    @Test
    fun `a job without tasks succeeds at once and does not hold up its queue`() =
        queueTest {
            val empty = Queue("empty", concurrency = 1) { it: Int -> it }

            val nothing = jobs.submit(SCAN, empty, emptyList())
            assertEquals(
                JobProgress(nothing.id, JobStatus.SUCCEEDED, total = 0, succeeded = 0, failed = 0),
                nothing.finished(),
            )

            val next = jobs.submit(SCAN, empty, listOf(1))
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
        }

    @Test
    fun `a run job runs tasks as its work adds them and holds its queue until the work returns`() =
        queueTest {
            val ran = Channel<Int>(Channel.UNLIMITED)
            val echo =
                Queue("echo", concurrency = 2) { it: Int ->
                    ran.send(it)
                    it
                }
            val release = CompletableDeferred<Unit>()

            val job =
                jobs.run(SCAN, echo) {
                    add(1)
                    assertEquals(1, ran.receive())
                    add(2)
                    assertEquals(2, ran.receive())
                    release.await()
                }
            assertEquals(
                JobProgress(job.id, JobStatus.ACTIVE, total = 2, succeeded = 2, failed = 0),
                job.progress.first { it.succeeded == 2 },
            )
            val next = jobs.submit(SCAN, echo, listOf(3))
            delay(200.milliseconds)
            assertEquals(JobStatus.WAITING, next.progress.first().status)

            release.complete(Unit)
            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
            assertEquals(JobStatus.SUCCEEDED, next.finished().status)
            assertEquals(listOf(1, 2), job.results().map { (it as TaskOutcome.Succeeded).result })
        }

    @Test
    fun `a job run after its queue is cancelled still finishes`() =
        queueTest {
            val echo = Queue("echo", concurrency = 1) { it: Int -> it }
            scope.cancel()

            val job = jobs.run(SCAN, echo) { add(1) }

            assertEquals(JobStatus.SUCCEEDED, job.finished().status)
        }

    @Test
    fun `the work of a run job starts only once the job is active`() =
        queueTest {
            val gate = CompletableDeferred<Unit>()
            val gated =
                Queue("gated", concurrency = 1) { it: Int ->
                    if (it == 0) gate.await()
                    it
                }
            val started = CompletableDeferred<Unit>()

            val first = jobs.submit(SCAN, gated, listOf(0))
            val second =
                jobs.run(SCAN, gated) {
                    started.complete(Unit)
                    add(1)
                }
            delay(200.milliseconds)
            assertEquals(false, started.isCompleted)
            assertEquals(JobStatus.WAITING, second.progress.first().status)

            gate.complete(Unit)
            assertEquals(listOf(TaskOutcome.Succeeded(1)), second.also { it.finished() }.results())
            assertEquals(JobStatus.SUCCEEDED, first.finished().status)
        }

    @Test
    fun `work that throws fails its job, with its error first`() =
        queueTest {
            val failing = Queue<Int, Unit>("failing", concurrency = 1) { error("broken $it") }

            val job =
                jobs.run(SCAN, failing) {
                    add(1)
                    awaitTasks()
                    error("Could not sweep")
                }

            assertEquals(
                JobProgress(job.id, JobStatus.COMPLETED_WITH_FAILURES, total = 1, succeeded = 0, failed = 1),
                job.finished(),
            )
            assertEquals("Could not sweep", job.error()?.message)
            val errors = jobs
                .watch(Duration.ZERO)
                .first()
                .changed
                .single()
                .errors
            assertEquals(listOf(TaskError(null, "Could not sweep"), TaskError(null, "broken 1")), errors)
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

            jobs.submit(SCAN, blocking, (1..100).toList())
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
            val requests = jobs.batching(SCAN, gated)

            requests.send(0)
            started.await()
            listOf(1, 2, 1).forEach { requests.send(it) }
            gate.complete(Unit)

            while (handled.size < 3) delay(10.milliseconds)
            delay(100.milliseconds)
            assertEquals(listOf(0, 1, 2), handled)
        }

    private suspend fun batchSizes(
        limits: BatchLimits,
        send: suspend SendChannel<Int>.() -> Unit,
    ): List<Int> {
        val batched = JobQueue(scope, limits)
        val sizes = CopyOnWriteArrayList<Int>()
        val subscribed = CompletableDeferred<Unit>()
        val watching =
            scope.launch {
                batched.watch(Duration.ZERO).collect { changes ->
                    subscribed.complete(Unit)
                    changes.changed.filter { it.progress.status.isFinished }.forEach { sizes += it.progress.total }
                }
            }
        subscribed.await()
        batched.batching(JobKind.FileChanges, Queue("batched", concurrency = 1) { it: Int -> it }).send()
        delay(limits.quiet * 3)
        watching.cancel()
        return sizes
    }

    @Test
    fun `requests that keep coming within the quiet period go into one job`() =
        queueTest {
            val sizes =
                batchSizes(BatchLimits(quiet = 200.milliseconds)) {
                    repeat(5) {
                        send(it)
                        delay(50.milliseconds)
                    }
                }
            assertEquals(listOf(5), sizes)
        }

    @Test
    fun `a full batch is sent without waiting for quiet`() =
        queueTest {
            val sizes = batchSizes(BatchLimits(quiet = 200.milliseconds, maxSize = 3)) { repeat(7) { send(it) } }
            assertEquals(listOf(3, 3, 1), sizes)
        }

    @Test
    fun `a steady trickle is sent once its first request waited long enough`() =
        queueTest {
            val sizes =
                batchSizes(BatchLimits(quiet = 200.milliseconds, maxWait = 500.milliseconds)) {
                    repeat(10) {
                        send(it)
                        delay(100.milliseconds)
                    }
                }
            assertEquals(10, sizes.sum())
            assertEquals(true, sizes.size >= 2, "one batch held $sizes for longer than it may wait")
        }

    @Test
    fun `watching starts with the unfinished jobs and the last finished runs of each kind`() =
        queueTest {
            val instant = Queue("instant", concurrency = 1) { it: Int -> it }
            val oldestScan = jobs.submit(SCAN, instant, listOf(0)).also { it.finished() }.id
            val change = jobs.submit(FILE_CHANGES, instant, listOf(0)).also { it.finished() }.id
            repeat(FINISHED_RUNS_KEPT) { jobs.submit(SCAN, instant, listOf(it)).finished() }
            val gate = CompletableDeferred<Unit>()
            val gated = Queue("gated", concurrency = 1) { _: Int -> gate.await() }
            val running = jobs.submit(SCAN, gated, listOf(1))
            running.progress.first { it.status == JobStatus.ACTIVE }

            val snapshot = jobs.watch(Duration.ZERO).first().changed
            val ids = snapshot.map { it.progress.jobId }

            assertEquals(FINISHED_RUNS_KEPT + 2, snapshot.size)
            assertEquals(false, oldestScan in ids, "the oldest scan makes room for the newest")
            assertEquals(true, change in ids, "scans do not push out a job of another kind")
            val last = snapshot.last()
            assertEquals(running.id, last.progress.jobId)
            assertEquals(JobStatus.ACTIVE, last.progress.status)
            assertNotEquals(null, last.startedAt)
            assertEquals(null, last.finishedAt)
            gate.complete(Unit)
        }

    @Test
    fun `a run that drops out of the history is reported as removed`() =
        queueTest {
            val instant = Queue("instant", concurrency = 1) { it: Int -> it }
            val first = jobs.submit(SCAN, instant, listOf(0)).also { it.finished() }
            val changes = Channel<JobChanges>(Channel.UNLIMITED)
            val watching = scope.launch { jobs.watch(Duration.ZERO).collect { changes.send(it) } }
            changes.receive()

            repeat(FINISHED_RUNS_KEPT) { jobs.submit(SCAN, instant, listOf(it)).finished() }

            val removed = mutableSetOf<Long>()
            while (first.id !in removed) removed += changes.receive().removed
            watching.cancel()
            assertEquals(setOf(first.id), removed)
        }

    @Test
    fun `a watcher that falls behind still ends up with every job's latest state`() =
        queueTest {
            val views = Channel<List<JobSummary>>(Channel.UNLIMITED)
            val resume = CompletableDeferred<Unit>()
            val watching =
                scope.launch {
                    jobs.watch(Duration.ZERO).collect {
                        views.send(it.changed)
                        resume.await()
                    }
                }
            assertEquals(emptyList(), views.receive(), "nothing has run yet")

            val done = jobs.submit(SCAN, Queue("instant", concurrency = 1) { it: Int -> it }, listOf(1))
            done.finished()
            val gate = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val busy =
                jobs.run(SCAN, Queue("gated", concurrency = 1) { _: Int -> gate.await() }) {
                    repeat(1000) { add(it) }
                    release.await()
                }
            resume.complete(Unit)

            val latest = mutableMapOf<Long, JobSummary>()
            while (latest[busy.id]?.progress?.total != 1000 || done.id !in latest) {
                views.receive().associateByTo(latest) { it.progress.jobId }
            }
            watching.cancel()
            gate.complete(Unit)
            release.complete(Unit)
            assertEquals(
                JobProgress(done.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                latest.getValue(done.id).progress,
            )
            assertNotEquals(null, latest.getValue(done.id).finishedAt)
        }

    @Test
    fun `a job keeps every failure with the subject it failed on`() =
        queueTest {
            val failing =
                Queue<Int, Unit>(
                    "failing",
                    concurrency = 1,
                    subject = { file("/books/$it.mp3") },
                ) { error("broken $it") }

            val job = jobs.submit(SCAN, failing, (1..3).toList())
            job.finished()

            val errors = jobs
                .watch(Duration.ZERO)
                .first()
                .changed
                .single { it.progress.jobId == job.id }
                .errors
            assertEquals((1..3).map { TaskError(file("/books/$it.mp3"), "broken $it") }, errors)
        }

    private fun file(path: String) = TaskSubject.File(null, path)

    @Test
    fun `cancelling the scope returns while a handler is still suspended`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val stuck =
                Queue("stuck", concurrency = 1) { _: Int ->
                    started.complete(Unit)
                    awaitCancellation()
                }

            jobs.submit(SCAN, stuck, listOf(1))
            started.await()

            scope.coroutineContext.job.cancelAndJoin()
        }
}
