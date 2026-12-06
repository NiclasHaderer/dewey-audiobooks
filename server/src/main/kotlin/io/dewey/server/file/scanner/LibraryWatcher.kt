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
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.io.path.name

class LibraryWatcher : KoinComponent {
    private val log = logger {}
    private val pipeline by inject<LibraryImportPipeline>()
    private val roots by inject<LibraryRoots>()
    private val scope by inject<CoroutineScope>()

    private val lock = ReentrantLock()
    internal var watching: Job? = null
        private set

    // Blocks until the folders are registered, which means querying the libraries and walking their trees, so
    // whether that happens in the background is the caller's decision: boot launches it so readiness is not
    // delayed, while a library mutation waits so no event can be missed afterwards. Closing the old watcher and
    // opening the new one share the lock, or two interleaved calls leave a watcher open that nothing can close.
    fun watch() =
        lock.withLock {
            stop()
            val folders = roots.all().flatMap { it.folders }.filter { it.toFile().isDirectory }
            if (folders.isEmpty()) {
                log.info { "No library folders to watch" }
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
            watching = scope.launch { eventLoop.await() }.apply { invokeOnCompletion { watcher.close() } }
            log.info { "Watching ${folders.size} library folder(s)" }
        }

    internal fun stop() =
        lock.withLock {
            watching?.let { runBlocking { it.cancelAndJoin() } }
            watching = null
        }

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
