package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.castTo
import org.jetbrains.exposed.v1.core.coalesce
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.min
import org.jetbrains.exposed.v1.core.wrapAsExpression
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock

class `05_ADD_CREATED_AT` : Migration() {
    private class Entity(
        name: String,
        now: Long,
    ) : UuidTable(name) {
        val createdAt = long("created_at").default(now)

        init {
            index(false, createdAt)
        }
    }

    private class Track(
        book: Entity,
    ) : UuidTable("track") {
        val book = reference("book_id", book)
        val fileModifiedAt = long("file_modified_at")
    }

    private class BookLink(
        name: String,
        ownerColumn: String,
        owner: Entity,
        book: Entity,
    ) : Table(name) {
        val ownerId = reference(ownerColumn, owner)
        val bookId = reference("book_id", book)
    }

    // Existing books date from their oldest file, and a series or author from its oldest book, so the library's
    // history still reads in order instead of everything appearing to be added at once. A modification time of 0
    // is 03 marking a file it could not read, not a real date, so it does not count.
    override fun migrate() {
        val transaction = TransactionManager.current()
        val now = Clock.System.now().toEpochMilliseconds()
        val book = Entity("book", now)
        val series = Entity("series", now)
        val author = Entity("author", now)
        for (table in listOf(book, series, author)) {
            SchemaUtils.addMissingColumnsStatements(table).forEach { transaction.exec(it) }
        }

        val track = Track(book)
        val seriesBook = BookLink("series_book", "series_id", series, book)
        val authorBook = BookLink("author_book", "author_id", author, book)
        val earliest =
            listOf(
                book to
                    track
                        .select(track.fileModifiedAt.min())
                        .where { (track.book eq book.id) and (track.fileModifiedAt greater 0L) },
                series to
                    seriesBook.innerJoin(book).select(book.createdAt.min()).where { seriesBook.ownerId eq series.id },
                author to
                    authorBook.innerJoin(book).select(book.createdAt.min()).where { authorBook.ownerId eq author.id },
            )
        for ((table, query) in earliest) {
            val oldest = wrapAsExpression<Long>(query).castTo(LongColumnType())
            table.update { it[table.createdAt] = coalesce(oldest, table.createdAt) }
        }
    }
}
