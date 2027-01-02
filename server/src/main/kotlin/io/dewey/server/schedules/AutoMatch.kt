package io.dewey.server.schedules

import io.dewey.metadata.MetadataProviderUnavailableException
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.LibraryEntityTable
import io.dewey.server.database.tables.SeriesTable
import io.dewey.server.file.scanner.LibraryEntityModel
import io.dewey.server.jobqueue.JobHandle
import io.dewey.server.jobqueue.JobKind
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.jobqueue.Queue
import io.dewey.server.jobqueue.TaskSubject
import io.dewey.server.repositories.AuthorRepository
import io.dewey.server.repositories.BookRepository
import io.dewey.server.repositories.SeriesRepository
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.statements.StatementInterceptor
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.uuid.Uuid

enum class MatchableEntity(
    val table: LibraryEntityTable,
    val provider: Column<String?>,
) {
    BOOK(BookTable, BookTable.provider),
    AUTHOR(AuthorTable, AuthorTable.provider),
    SERIES(SeriesTable, SeriesTable.provider),
}

data class AutoMatchRequest(
    val entity: MatchableEntity,
    val id: Uuid,
    val libraryId: Uuid,
    val refusals: Int = 0,
)

private val SYSTEM_USER = Uuid.NIL

private const val WORKERS = 2

private const val MAX_RETRIES = 5

private class MatchPostponedException(
    message: String,
) : Exception(message)

class AutoMatcher : KoinComponent {
    private val bookRepository: BookRepository by inject()
    private val authorRepository: AuthorRepository by inject()
    private val seriesRepository: SeriesRepository by inject()

    private val scope by inject<CoroutineScope>()
    private val postponed = ConcurrentHashMap.newKeySet<AutoMatchRequest>()

    private val log = logger {}

    private val matches =
        Queue(
            "auto-match",
            concurrency = WORKERS,
            subject = { request: AutoMatchRequest -> TaskSubject.Item(request.libraryId, request.entity, request.id) },
        ) { request ->
            runCatching { matchOrPostpone(request) }
                .onFailure {
                    when (it) {
                        is CancellationException -> Unit
                        is MatchPostponedException -> log.debug { "Postponed $request: ${it.message}" }
                        else -> log.error(it) { "Could not auto match $request" }
                    }
                }.getOrThrow()
        }

    private val jobs by inject<JobQueue>()

    private val requests by lazy { jobs.batching(JobKind.AutoMatch(null), matches) }

    // The matcher reads through its own connection, which cannot see the new row before the commit
    context(_: Transaction)
    fun matchOnCommit(request: AutoMatchRequest) {
        TransactionManager.current().registerInterceptor(
            object : StatementInterceptor {
                override fun afterCommit(transaction: Transaction) {
                    requests.trySend(request)
                }
            },
        )
    }

    /** Does not wait for a paused provider here, because that would block the matches of all the others. */
    private suspend fun matchOrPostpone(request: AutoMatchRequest) {
        try {
            match(request)
        } catch (e: MetadataProviderUnavailableException) {
            val wait = e.retryAfter ?: throw e
            // One bad request must not use up the tries of all the others
            val refusals = if (e.paused) request.refusals else request.refusals + 1
            if (refusals > MAX_RETRIES) throw e
            postpone(request.copy(refusals = refusals), wait)
            throw MatchPostponedException("${e.message}. This is tried again in ${wait.inWholeSeconds + 1}s.")
        }
    }

    private fun postpone(
        request: AutoMatchRequest,
        wait: Duration,
    ) {
        // The schedule can ask for an item that already waits
        val item = request.copy(refusals = 0)
        if (!postponed.add(item)) return
        scope.launch {
            delay(wait)
            postponed -= item
            requests.send(request)
        }
    }

    private suspend fun match(request: AutoMatchRequest) {
        if (transaction { alreadyMatched(request) }) return
        try {
            when (request.entity) {
                MatchableEntity.BOOK -> bookRepository.autoMatch(SYSTEM_USER, request.id, request.libraryId)
                MatchableEntity.AUTHOR -> authorRepository.autoMatch(SYSTEM_USER, request.id, request.libraryId)
                MatchableEntity.SERIES -> seriesRepository.autoMatch(SYSTEM_USER, request.id, request.libraryId)
            }
            log.info { "Matched ${request.entity} ${request.id}" }
        } catch (e: ErrorResponse) {
            if (e.status != HttpStatusCode.NotFound) throw e
            log.info { "No match for ${request.entity} ${request.id}: ${e.error}" }
        }
    }

    fun matchUnmatched(library: LibraryEntityModel): JobHandle<Unit> =
        jobs.run(JobKind.AutoMatch(library.id), matches, dedup = true) {
            val unmatched =
                transaction {
                    MatchableEntity.entries.flatMap { entity ->
                        val table = entity.table
                        table
                            .select(table.id)
                            .where { (table.library eq library.id) and entity.provider.isNull() and table.visible }
                            .map { AutoMatchRequest(entity, it[table.id].value, library.id) }
                    }
                }
            log.info { "Matching ${unmatched.size} items without a match in library ${library.id}" }
            unmatched.forEach(::add)
        }

    context(_: Transaction)
    private fun alreadyMatched(request: AutoMatchRequest): Boolean {
        val table = request.entity.table
        return table
            .select(request.entity.provider)
            .where { table.id eq request.id }
            .firstOrNull()
            ?.get(request.entity.provider) != null
    }
}
