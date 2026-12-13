package io.dewey.server.file.scanner

import io.dewey.server.common.extensions.canonical
import io.dewey.server.common.extensions.hasAudioExtension
import io.dewey.server.jobqueue.ScanReason
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.methvin.watcher.DirectoryChangeEvent
import io.methvin.watcher.DirectoryWatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.nio.file.Path
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.uuid.Uuid

class LibraryWatcher : KoinComponent {
    private val log = logger {}
    private val pipeline by inject<LibraryImportPipeline>()
    private val roots by inject<LibraryRoots>()
    private val scope by inject<CoroutineScope>()

    internal class Watching(
        val folders: List<Path>,
        val job: Job,
    )

    private val lock = ReentrantLock()
    private val watching = mutableMapOf<Uuid, Watching>()
    private var started = false

    internal fun watching(libraryId: Uuid): Watching? = lock.withLock { watching[libraryId] }

    fun start() = lock.withLock { started = true }

    fun watch(library: LibraryEntityModel): Unit =
        lock.withLock {
            if (!started) return
            val folders = library.folders.filter { it.isDirectory() }
            if (watching[library.id]?.folders == folders) return
            stop(library.id)
            if (folders.isEmpty()) {
                log.info { "No folders to watch for library '${library.name}'" }
                return
            }

            val watcher =
                DirectoryWatcher
                    .builder()
                    .paths(folders)
                    // Hashing costs a full-tree stat sweep on boot and a resident hash per file, and only
                    // buys duplicate suppression, which needsAnalysis already does from the database.
                    .fileHashing(false)
                    .fileTreeVisitor(IgnoreAwareVisitor)
                    .listener(::onEvent)
                    .build()
            val eventLoop = watcher.watchAsync(Dispatchers.IO.asExecutor())
            // A completion handler rather than a finally, so the watcher is closed even when the scope is already
            // cancelled and the coroutine never runs
            val job = scope.launch { eventLoop.await() }.apply { invokeOnCompletion { watcher.close() } }
            watching[library.id] = Watching(folders, job)
            log.info { "Watching ${folders.size} folder(s) of library '${library.name}'" }
        }

    fun stop(libraryId: Uuid) =
        lock.withLock {
            watching.remove(libraryId)?.let { runBlocking { it.job.cancelAndJoin() } }
        }

    internal fun stop() = lock.withLock { watching.keys.toList().forEach(::stop) }

    // Nothing but classification: whether a path is ignored, gone, still being copied or already current is
    // decided by the worker that picks the item up, so there is exactly one place that knows those rules.
    internal fun onEvent(event: DirectoryChangeEvent) {
        if (event.eventType() == DirectoryChangeEvent.EventType.OVERFLOW) {
            // Overflow means the OS dropped an unknown set of events, deletions among them, and a subtree
            // walk can only find files that exist. Only a scan can reap what is already gone.
            val root = event.rootPath()?.canonical() ?: return
            val library = roots.owning(root) ?: return
            log.info { "Watch events were dropped, rescanning library '${library.name}'" }
            pipeline.scan(library.id, ScanReason.MISSED_FILE_CHANGES)
            return
        }

        val path = event.path()?.canonical() ?: return
        if (event.isDirectory || path.name == IGNORE_FILE || path.hasAudioExtension()) pipeline.enqueue(path)
    }
}
