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
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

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

            val job = jobs.submit(JobType.SCAN, double, listOf(1, 2, 3, 4))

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

            val job = jobs.submit(JobType.SCAN, flaky, listOf(1, 2, 3))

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

            val job = jobs.submit(JobType.SCAN, timeout, listOf(1))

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

            val first = jobs.submit(JobType.SCAN, serial, listOf(0))
            val second = jobs.submit(JobType.SCAN, serial, listOf(1))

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

            val job = jobs.submit(JobType.SCAN, capped, (1..8).toList())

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

            val running = jobs.submit(JobType.SCAN, dedup, listOf(1), dedupKey = "album:42")
            val waiting = jobs.submit(JobType.SCAN, dedup, listOf(2), dedupKey = "album:42")
            val duplicate = jobs.submit(JobType.SCAN, dedup, listOf(3, 4), dedupKey = "album:42")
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

            val first = jobs.submit(JobType.SCAN, gated, listOf(0))
            val empty = jobs.open(JobType.SCAN, gated)
            val last = jobs.submit(JobType.SCAN, gated, listOf(1))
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
            val job = jobs.open(JobType.SCAN, echo)

            scope.cancel()

            assertFailsWith<CancellationException> { job.add(1) }
        }

    @Test
    fun `a job without tasks succeeds at once and does not hold up its queue`() =
        queueTest {
            val empty = Queue("empty", concurrency = 1) { it: Int -> it }

            val nothing = jobs.submit(JobType.SCAN, empty, emptyList())
            assertEquals(
                JobProgress(nothing.id, JobStatus.SUCCEEDED, total = 0, succeeded = 0, failed = 0),
                nothing.finished(),
            )

            val next = jobs.submit(JobType.SCAN, empty, listOf(1))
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

            val job = jobs.open(JobType.SCAN, echo)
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

            val holding = jobs.open(JobType.SCAN, echo)
            val next = jobs.submit(JobType.SCAN, echo, listOf(1))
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

            val first = jobs.submit(JobType.SCAN, gated, listOf(0))
            val second = jobs.open(JobType.SCAN, gated)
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

            jobs.submit(JobType.SCAN, blocking, (1..100).toList())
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
            val requests = jobs.batching(JobType.SCAN, gated)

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
        batched.batching(JobType.FILE_CHANGES, Queue("batched", concurrency = 1) { it: Int -> it }).send()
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
    fun `watching starts with the unfinished jobs and the last finished runs of each type`() =
        queueTest {
            val instant = Queue("instant", concurrency = 1) { it: Int -> it }
            val oldestScan = jobs.submit(JobType.SCAN, instant, listOf(0)).also { it.finished() }.id
            val change = jobs.submit(JobType.FILE_CHANGES, instant, listOf(0)).also { it.finished() }.id
            repeat(FINISHED_RUNS_KEPT) { jobs.submit(JobType.SCAN, instant, listOf(it)).finished() }
            val gate = CompletableDeferred<Unit>()
            val gated = Queue("gated", concurrency = 1) { _: Int -> gate.await() }
            val running = jobs.submit(JobType.SCAN, gated, listOf(1))
            running.progress.first { it.status == JobStatus.ACTIVE }

            val snapshot = jobs.watch(Duration.ZERO).first().changed
            val ids = snapshot.map { it.progress.jobId }

            assertEquals(FINISHED_RUNS_KEPT + 2, snapshot.size)
            assertEquals(false, oldestScan in ids, "the oldest scan makes room for the newest")
            assertEquals(true, change in ids, "scans do not push out a job of another type")
            val last = snapshot.last()
            assertEquals(running.id to "gated", last.progress.jobId to last.queue)
            assertEquals(JobStatus.ACTIVE, last.progress.status)
            assertNotEquals(null, last.startedAt)
            assertEquals(null, last.finishedAt)
            gate.complete(Unit)
        }

    @Test
    fun `a run that drops out of the history takes its parts along and is reported as removed`() =
        queueTest {
            val parts = Queue("parts", concurrency = 1) { it: Int -> it }
            val runs =
                Queue("runs", concurrency = 1) { _: Int ->
                    jobs
                        .open(JobType.SCAN, parts)
                        .apply { complete() }
                        .handle.id
                }
            val first = jobs.submit(JobType.SCAN, runs, listOf(1)).also { it.finished() }
            val part = (first.results().single() as TaskOutcome.Succeeded).result
            val changes = Channel<JobChanges>(Channel.UNLIMITED)
            val watching = scope.launch { jobs.watch(Duration.ZERO).collect { changes.send(it) } }
            changes.receive()

            repeat(FINISHED_RUNS_KEPT) { jobs.submit(JobType.SCAN, runs, listOf(it)).finished() }

            val removed = mutableSetOf<Long>()
            while (first.id !in removed) removed += changes.receive().removed
            watching.cancel()
            assertEquals(setOf(first.id, part), removed)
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

            val done = jobs.submit(JobType.SCAN, Queue("instant", concurrency = 1) { it: Int -> it }, listOf(1))
            done.finished()
            val gate = CompletableDeferred<Unit>()
            val busy = jobs.open(JobType.SCAN, Queue("gated", concurrency = 1) { _: Int -> gate.await() })
            repeat(1000) { busy.add(it) }
            resume.complete(Unit)

            val latest = mutableMapOf<Long, JobSummary>()
            while (latest[busy.handle.id]?.progress?.total != 1000 || done.id !in latest) {
                views.receive().associateByTo(latest) { it.progress.jobId }
            }
            watching.cancel()
            gate.complete(Unit)
            busy.complete()
            assertEquals(
                JobProgress(done.id, JobStatus.SUCCEEDED, total = 1, succeeded = 1, failed = 0),
                latest.getValue(done.id).progress,
            )
            assertNotEquals(null, latest.getValue(done.id).finishedAt)
        }

    @Test
    fun `a job opened by a task belongs to that task's job, one opened elsewhere to none`() =
        queueTest {
            val parentSubject = JobSubject.Library(Uuid.random())
            val childSubject = JobSubject.Library(Uuid.random())
            val children = Queue("children", concurrency = 1) { it: Int -> it }
            val parents =
                Queue("parents", concurrency = 1) { _: Int ->
                    jobs
                        .open(JobType.SCAN, children, childSubject)
                        .apply { complete() }
                        .handle.id
                }

            val parent = jobs.submit(JobType.SCAN, parents, listOf(1), parentSubject)
            parent.finished()
            val child = (parent.results().single() as TaskOutcome.Succeeded).result
            val unrelated =
                jobs
                    .open(JobType.FILE_CHANGES, children)
                    .apply { complete() }
                    .handle.id

            val byId =
                jobs
                    .watch(Duration.ZERO)
                    .first()
                    .changed
                    .associateBy { it.progress.jobId }
            assertEquals(parentSubject to null, byId.getValue(parent.id).let { it.subject to it.parentId })
            assertEquals(childSubject to parent.id, byId.getValue(child).let { it.subject to it.parentId })
            assertEquals(JobType.FILE_CHANGES to null, byId.getValue(unrelated).let { it.type to it.parentId })
        }

    @Test
    fun `a job keeps its first failures with the subject each failed on`() =
        queueTest {
            val failing =
                Queue<Int, Unit>(
                    "failing",
                    concurrency = 1,
                    subject = { file("/books/$it.mp3") },
                ) { error("broken $it") }

            val job = jobs.submit(JobType.SCAN, failing, (1..TASK_ERRORS_KEPT + 2).toList())
            job.finished()

            val errors = jobs
                .watch(Duration.ZERO)
                .first()
                .changed
                .single { it.progress.jobId == job.id }
                .errors
            assertEquals((1..TASK_ERRORS_KEPT).map { TaskError(file("/books/$it.mp3"), "broken $it") }, errors)
        }

    @Test
    fun `an error message leaves out a whole mention of its file and nothing else`() {
        val cases =
            listOf(
                Triple("/books/a.mp3", "Could not read /books/a.mp3", "Could not read"),
                Triple("/books/a.mp3", "Could not process '/books/a.mp3':", "Could not process"),
                Triple("/a/b.mp3", "Could not read /a/b.mp3.part", "Could not read /a/b.mp3.part"),
            )
        for ((path, message, kept) in cases) {
            assertEquals(TaskError(file(path), kept), taskError(file(path), IllegalStateException(message)), message)
        }
        val io = taskError(file("/books/a.mp3"), java.io.IOException())
        assertEquals(TaskError(file("/books/a.mp3"), "IOException"), io)
        val library = JobSubject.Library(Uuid.random())
        assertEquals(
            TaskError(library, "Could not scan:"),
            taskError(library, IllegalStateException("Could not scan:")),
        )
    }

    private fun file(path: String) = JobSubject.File(null, path)

    @Test
    fun `cancelling the scope returns while a handler is still suspended`() =
        queueTest {
            val started = CompletableDeferred<Unit>()
            val stuck =
                Queue("stuck", concurrency = 1) { _: Int ->
                    started.complete(Unit)
                    awaitCancellation()
                }

            jobs.submit(JobType.SCAN, stuck, listOf(1))
            started.await()

            scope.coroutineContext.job.cancelAndJoin()
        }
}
