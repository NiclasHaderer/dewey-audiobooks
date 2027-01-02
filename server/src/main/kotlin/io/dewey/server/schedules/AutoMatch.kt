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
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.coroutines.cancellation.CancellationException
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
    val rematch: Boolean = false,
    val retries: Int = 0,
)

private val SYSTEM_USER = Uuid.NIL

private const val WORKERS = 2

private const val MAX_RETRIES = 5

class AutoMatcher : KoinComponent {
    private val bookRepository: BookRepository by inject()
    private val authorRepository: AuthorRepository by inject()
    private val seriesRepository: SeriesRepository by inject()

    private val scope by inject<CoroutineScope>()

    private val log = logger {}

    private val matches = queue("auto-match")

    // A rematch of a library takes hours, which new books must not wait for
    private val rematches = queue("auto-rematch")

    private fun queue(name: String) =
        Queue(
            name,
            concurrency = WORKERS,
            subject = { request: AutoMatchRequest -> TaskSubject.Item(request.libraryId, request.entity, request.id) },
        ) { request ->
            runCatching { match(request) }.onFailure { retryOrLog(request, it) }.getOrThrow()
        }

    private val jobs by inject<JobQueue>()

    private val requests by lazy { jobs.batching(JobKind.AutoMatch(null, rematch = false), matches) }
    private val rematchRequests by lazy { jobs.batching(JobKind.AutoMatch(null, rematch = true), rematches) }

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

    private fun retryOrLog(
        request: AutoMatchRequest,
        failure: Throwable,
    ) {
        if (failure is CancellationException) return
        val wait = (failure as? MetadataProviderUnavailableException)?.retryAfter
        if (wait == null || request.retries == MAX_RETRIES) {
            log.error(failure) { "Could not auto match $request" }
            return
        }
        // Waiting in the queue would block all the other matches
        scope.launch {
            delay(wait)
            (if (request.rematch) rematchRequests else requests).send(request.copy(retries = request.retries + 1))
        }
    }

    private suspend fun match(request: AutoMatchRequest) {
        if (!request.rematch && transaction { alreadyMatched(request) }) return
        try {
            val repository =
                when (request.entity) {
                    MatchableEntity.BOOK -> bookRepository
                    MatchableEntity.AUTHOR -> authorRepository
                    MatchableEntity.SERIES -> seriesRepository
                }
            repository.autoMatch(SYSTEM_USER, request.id, request.libraryId, keepMatch = true)
            log.info { "Matched ${request.entity} ${request.id}" }
        } catch (e: ErrorResponse) {
            if (e.status != HttpStatusCode.NotFound) throw e
            log.info { "No match for ${request.entity} ${request.id}: ${e.error}" }
        }
    }

    /** Matches what has no match yet, or with [rematch] everything in the library. */
    fun match(
        library: LibraryEntityModel,
        rematch: Boolean,
    ): JobHandle<Unit> =
        jobs.run(JobKind.AutoMatch(library.id, rematch), if (rematch) rematches else matches, dedup = true) {
            val items =
                transaction {
                    MatchableEntity.entries.flatMap { entity ->
                        val table = entity.table
                        table
                            .select(table.id)
                            .where { (table.library eq library.id) and table.visible }
                            .apply { if (!rematch) andWhere { entity.provider.isNull() } }
                            .map { AutoMatchRequest(entity, it[table.id].value, library.id, rematch) }
                    }
                }
            log.info { "Matching ${items.size} items in library ${library.id}, rematch: $rematch" }
            items.forEach(::add)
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
