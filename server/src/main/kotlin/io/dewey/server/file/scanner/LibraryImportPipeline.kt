package io.dewey.server.file.scanner

import io.dewey.server.common.extensions.hasAudioExtension
import io.dewey.server.common.extensions.nextExecution
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.tables.LibraryTable
import io.dewey.server.file.TrackManager
import io.dewey.server.jobqueue.JobHandle
import io.dewey.server.jobqueue.JobKind
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.JobStatus
import io.dewey.server.jobqueue.Queue
import io.dewey.server.jobqueue.ScanReason
import io.dewey.server.jobqueue.TaskSubject
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.name
import kotlin.io.path.readAttributes
import kotlin.time.toKotlinDuration
import kotlin.uuid.Uuid

data class ScanRequest(
    val libraryId: Uuid,
    val reanalyze: Boolean = false,
)

private sealed interface LibraryWork {
    val path: Path

    data class FileImport(
        override val path: Path,
        val library: LibraryEntityModel,
        val reanalyze: Boolean,
    ) : LibraryWork

    data class WatchChange(
        override val path: Path,
    ) : LibraryWork
}

internal fun MutableSet<Path>.addCovering(path: Path) {
    if (any { path.startsWith(it) }) return
    removeAll { it.startsWith(path) }
    add(path)
}

class LibraryImportPipeline : KoinComponent {
    private val log = logger {}
    private val config by inject<DeweyConfig>()
    private val trackManager by inject<TrackManager>()
    private val roots by inject<LibraryRoots>()
    private val cleanup by inject<LibraryCleanup>()

    private val scans =
        Queue("scans", concurrency = 1) { request: ScanRequest -> scanLibrary(request.libraryId, request.reanalyze) }

    // Scans and watch changes share this queue, so its one active job at a time is what keeps them apart
    private val libraryWork =
        Queue(
            "library",
            concurrency = config.importThreads,
            subject = { work: LibraryWork ->
                when (work) {
                    is LibraryWork.FileImport -> TaskSubject.File(work.library.id, "${work.path}")
                    is LibraryWork.WatchChange -> TaskSubject.File(null, "${work.path}")
                }
            },
        ) { work -> handle(work) }

    private val settling = ConcurrentHashMap.newKeySet<Path>()

    private val jobs by inject<JobQueue>()

    // A scan holds the queue too, so changes that arrive during one wait and are merged into the batch after it, and
    // a burst of events costs one check per folder
    private val watchChanges by lazy {
        jobs.batching(JobKind.FileImports(null), libraryWork, LibraryWork::WatchChange, MutableSet<Path>::addCovering)
    }

    // Files are analyzed in parallel but written one at a time: tracks imported together share authors and series,
    // and with no unique index on either, two concurrent writers would each create them
    private val writeLock = ReentrantLock()

    private val scope by inject<CoroutineScope>()

    fun start() {
        // Here rather than in the loop, so only the libraries that exist at startup are scanned right away
        scanAll(ScanReason.STARTUP)
        scope.launch { scanOnSchedule() }
    }

    fun enqueue(path: Path) {
        watchChanges.trySend(path)
    }

    // Events for a file that is already waiting change nothing, so a file that keeps getting them is not postponed
    // forever
    private fun settle(
        path: Path,
        millis: Long,
    ) {
        if (!settling.add(path)) return
        scope.launch {
            delay(millis)
            settling.remove(path)
            watchChanges.trySend(path)
        }
    }

    fun scan(
        libraryId: Uuid,
        reason: ScanReason,
        reanalyze: Boolean = false,
    ): JobHandle<Unit> =
        jobs.submit(
            JobKind.Scan(libraryId, reanalyze, reason),
            scans,
            listOf(ScanRequest(libraryId, reanalyze)),
            dedupKey = "$libraryId:$reanalyze",
        )

    private suspend fun scanOnSchedule() {
        while (true) {
            delay(Duration.between(LocalDateTime.now(), config.fullScanCron.nextExecution()).toKotlinDuration())
            // Or one failed lookup of the libraries would end the full scans for good
            runCatching { scanAll(ScanReason.SCHEDULE) }.onFailure { log.error(it) { "Could not start the full scan" } }
        }
    }

    private fun scanAll(reason: ScanReason) = roots.all().forEach { scan(it.id, reason) }

    private suspend fun scanLibrary(
        libraryId: Uuid,
        reanalyze: Boolean,
    ) {
        val library = roots.of(libraryId)
        if (library == null) {
            log.warn { "Library $libraryId no longer exists, not scanning it" }
            return
        }
        log.info { "Scanning library '${library.name}'" }
        // The bump and the walk are one operation: everything the walk does not stamp is what the sweep collects.
        // Only once the watch events are written: one applied after the bump would carry the new index for a file
        // the walk may not find any more, and the sweep would keep its track.
        walkLibrary(library, reanalyze) { bumpScanIndex(libraryId) }
    }

    internal fun bumpScanIndex(libraryId: Uuid) =
        transaction {
            val current =
                LibraryTable
                    .select(LibraryTable.scanIndex)
                    .where { LibraryTable.id eq libraryId }
                    .single()[LibraryTable.scanIndex]
            LibraryTable.update({ LibraryTable.id eq libraryId }) { it[scanIndex] = current + 1uL }
        }

    internal suspend fun walkLibrary(
        library: LibraryEntityModel,
        reanalyze: Boolean = false,
        onWatchEventsWritten: () -> Unit = {},
    ) {
        val job = jobs.open(JobKind.FileImports(library.id), libraryWork)
        try {
            // Active means every earlier job of the queue has finished, and a task only finishes once it has written,
            // so every watch change is in the database by now
            job.handle.progress.first { it.status == JobStatus.ACTIVE }
            onWatchEventsWritten()

            walk(library) { job.add(LibraryWork.FileImport(it, library, reanalyze)) }
            // Not completed yet, so the job still holds the queue and no watch change runs before the sweep
            job.handle.progress.first { it.tasksDone }

            // Unconditional: whatever could not be read was stamped as seen, so nothing left unstamped is
            // anything but gone
            write {
                cleanup.removeStaleTracks(library.id)
                cleanup.removeOrphans(library.id)
            }
        } finally {
            job.complete()
        }
    }

    private suspend fun walk(
        library: LibraryEntityModel,
        onAudioFile: (Path) -> Unit,
    ) {
        val context = currentCoroutineContext()
        for (root in library.folders) {
            // an unreadable or empty root is far more likely to be a broken mount
            // than a library someone emptied, and the sweep cannot tell the difference.
            val children = runCatching { Files.newDirectoryStream(root).use { it.count() } }.getOrDefault(0)
            if (children == 0) {
                log.error { "Library root '$root' is missing, unreadable or empty" }
                keepSubtree(root, library.id)
                continue
            }
            walkAudioFiles(
                root,
                // Blocking, so this is where a stop reaches a walk through folders without any audio files
                onDirectory = { context.ensureActive() },
                onIgnoredDirectory = { log.debug { "Ignoring directory '$it'" } },
                onFailure = { path, failure ->
                    // Its files were never listed, so there is nothing to stamp by name. Stamping by prefix
                    // is what keeps a folder we could not read from reading as a folder that was emptied.
                    log.error(failure) { "Could not read '$path'" }
                    keepSubtree(path, library.id)
                },
                onAudioFile = onAudioFile,
            )
        }
    }

    private fun keepSubtree(
        path: Path,
        libraryId: Uuid,
    ) = write { trackManager.touchFolder(path, libraryId) }

    private fun handle(work: LibraryWork) {
        try {
            when (work) {
                is LibraryWork.FileImport -> importFile(work.path, work.library, work.reanalyze)
                is LibraryWork.WatchChange -> processWatch(work.path)
            }
        } catch (throwable: Throwable) {
            log.error(throwable) { "Could not process '${work.path}'" }
            // Listed but unreadable. Keeping the stamp is the whole difference between "I could not read
            // this" and "this is gone", and only the second one may delete a track.
            if (work is LibraryWork.FileImport) {
                runCatching { touch(work.path, work.library.id) }.onFailure(throwable::addSuppressed)
            }
            throw throwable
        }
    }

    private fun processWatch(path: Path) {
        val library = roots.owning(path) ?: return
        val root = library.folders.first { path.startsWith(it) }

        val attributes =
            try {
                path.readAttributes<BasicFileAttributes>(LinkOption.NOFOLLOW_LINKS)
            } catch (_: NoSuchFileException) {
                null
            } catch (unreadable: IOException) {
                // Not gone, only unreadable: a chmod or a mount that blinked must never turn into a delete.
                // If it really is gone, the next stat says so and the scan sweep collects it.
                log.warn(unreadable) { "Skipping '$path': could not tell whether it exists" }
                return
            }

        if (path.name == IGNORE_FILE) {
            val folder = path.parent ?: return
            // Inverted: the marker appearing means the folder has to go, and it disappearing brings it back
            if (attributes != null) {
                removeSubtree(folder, library.id)
            } else {
                watchChanges.trySend(folder)
            }
            return
        }

        if (attributes == null) {
            removeSubtree(path, library.id)
            return
        }

        // The only upward marker walk in the system: watch events arrive as a bare path with no context
        if (isIgnored(path, root)) {
            removeSubtree(path, library.id)
            return
        }

        if (attributes.isDirectory) {
            walkAudioFiles(path, onIgnoredDirectory = { removeSubtree(it, library.id) }) { watchChanges.trySend(it) }
            return
        }

        if (!path.hasAudioExtension()) return

        importFile(path, library)
    }

    private fun importFile(
        path: Path,
        library: LibraryEntityModel,
        reanalyze: Boolean = false,
    ) {
        // A file that is still being copied parses as a valid but wrong track, so wait until it stops changing.
        // A future mtime is a file server whose clock runs ahead, which must not mean "never import this".
        val age = System.currentTimeMillis() - path.getLastModifiedTime().toMillis()
        if (age in 0..<config.settleMillis) {
            // A file being copied over keeps its old track until then, instead of a scan sweeping it
            touch(path, library.id)
            settle(path, config.settleMillis - age)
            return
        }
        if (!reanalyze && !trackManager.needsAnalysis(path)) {
            touch(path, library.id)
            return
        }
        val outcome = trackManager.analyze(path, library)
        if (outcome != null) {
            write { trackManager.insert(outcome, library.id) }
        } else {
            // The walk listed it, so it exists; analysis failing says nothing about that
            touch(path, library.id)
        }
    }

    private fun touch(
        path: Path,
        libraryId: Uuid,
    ) = write { trackManager.touch(listOf(path), libraryId) }

    private fun removeSubtree(
        folder: Path,
        libraryId: Uuid,
    ) = write {
        trackManager.removeFolder(folder, libraryId)
        cleanup.removeOrphans(libraryId)
    }

    private fun <T> write(block: () -> T): T = writeLock.withLock(block)
}
