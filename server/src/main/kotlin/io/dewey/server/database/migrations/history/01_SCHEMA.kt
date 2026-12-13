package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.core.ReferenceOption.CASCADE
import org.jetbrains.exposed.v1.core.ReferenceOption.SET_NULL
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

class `01_SCHEMA` : Migration() {
    private object User : UuidTable("user") {
        val username = varchar("username", 255).uniqueIndex()
        val passwordHash = varchar("password_hash", 255)
        val admin = bool("admin").default(false)
        val tokenVersion = integer("token_version")
    }

    private object AccessToken : UuidTable("access_token") {
        val user = reference("user_id", User, onDelete = CASCADE).index()
        val name = text("name")
        val permissions = text("permissions")
        val createdAt = long("created_at")
        val lastUsedAt = long("last_used_at").nullable()
        val expiresAt = long("expires_at").nullable()

        init {
            uniqueIndex(user, name)
        }
    }

    private object Library : UuidTable("library") {
        val name = varchar("name", 255)
        val icon = text("icon").nullable()
        val scanIndex = ulong("scan_index").default(0uL)
        val folders = text("folders")
        val preferEmbeddedMetadata = bool("prefer_embedded_metadata").default(false)
        val metadataAgents = text("metadata_agents")
        val combineMetadataAgentFields = bool("combine_metadata_agent_fields").default(true)
        val fileScanners = text("file_scanners")
        val combineFileScannerFields = bool("combine_file_scanner_fields").default(true)
        val language = varchar("language", 255)
        val region = varchar("region", 255)
    }

    private object Image : UuidTable("image") {
        val image = blob("image")
    }

    private abstract class LibraryEntity(
        table: String,
        nameColumn: String,
    ) : UuidTable(table) {
        val library = reference("library_id", Library, onDelete = CASCADE).index()
        val deferDeletionUntil = long("defer_deletion_until").nullable()
        val name = text(nameColumn, collate = "NOCASE")
        val taggedName = text("tagged_name", collate = "NOCASE").nullable()

        init {
            index(false, library, name, deferDeletionUntil)
            index(false, library, taggedName)
        }
    }

    private object Author : LibraryEntity("author", "name") {
        val biography = text("biography").nullable()
        val website = varchar("website", 255).nullable()
        val birthDate = text("birth_date").nullable()
        val bornIn = varchar("born_in", 255).nullable()
        val deathDate = text("death_date").nullable()
        val provider = varchar("provider", 255).nullable()
        val providerId = varchar("provider_id", 255).nullable()
        val imageId = reference("image_id", Image, onDelete = SET_NULL).nullable()
        val locked = text("locked").default("[]")
    }

    private object Book : LibraryEntity("book", "title") {
        val releaseDate = text("release_date").nullable()
        val publisher = varchar("publisher", 255).nullable()
        val language = varchar("language", 255).nullable()
        val description = text("description").nullable()
        val isbn = varchar("isbn", 255).nullable()
        val asin = varchar("asin", 255).nullable()
        val provider = varchar("provider", 255).nullable()
        val providerId = varchar("provider_id", 255).nullable()
        val providerRating = float("provider_rating").nullable()
        val coverId = reference("cover_id", Image, onDelete = SET_NULL).nullable()
        val genres = text("genres").nullable()
        val narrators = text("narrators").nullable()
        val chapters = text("chapters").nullable()
        val locked = text("locked").default("[]")
    }

    private object Series : LibraryEntity("series", "title") {
        val totalBooks = integer("total_books").nullable()
        val primaryWorks = integer("primary_works").nullable()
        val description = text("description").nullable()
        val provider = varchar("provider", 255).nullable()
        val providerId = varchar("provider_id", 255).nullable()
        val coverId = reference("cover_id", Image, onDelete = SET_NULL).nullable()
        val locked = text("locked").default("[]")
    }

    private object AuthorBook : Table("author_book") {
        val author = reference("author_id", Author, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = CASCADE).index()
        override val primaryKey = PrimaryKey(author, book)
    }

    private object SeriesBook : Table("series_book") {
        val series = reference("series_id", Series, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = CASCADE).index()
        val seriesIndex = float("series_index").nullable()
        override val primaryKey = PrimaryKey(series, book)
    }

    private object LibraryUser : Table("library_user") {
        val library = reference("library_id", Library, onDelete = CASCADE)
        val user = reference("user_id", User, onDelete = CASCADE).index()
        val permissions = varchar("permissions", 16)
        override val primaryKey = PrimaryKey(library, user)
    }

    private object ProgressLog : UuidTable("progress_log") {
        val user = reference("user_id", User, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = CASCADE)
        val library = reference("library_id", Library, onDelete = CASCADE).index()
        val positionMs = long("position_ms")
        val at = long("at")

        init {
            index(false, user, at)
            index(false, user, book)
        }
    }

    private object Track : UuidTable("track") {
        val title = text("title")
        val durationMs = long("duration_ms")
        val fileModifiedAt = long("file_modified_at")
        val path = text("path").uniqueIndex()
        val book = reference("book_id", Book, onDelete = CASCADE).index()
        val library = reference("library_id", Library, onDelete = CASCADE).index()
        val scanIndex = ulong("scan_index")
        val trackNr = integer("track_nr").nullable()
        val chapters = text("chapters").default("[]")
    }

    private object UserBookProgress : Table("user_book_progress") {
        val user = reference("user_id", User, onDelete = CASCADE)
        val book = reference("book_id", Book, onDelete = CASCADE)
        val library = reference("library_id", Library, onDelete = CASCADE).index()
        val positionMs = long("position_ms")
        val updatedAt = long("updated_at")
        val finishedAt = long("finished_at").nullable()
        val dismissedAt = long("dismissed_at").nullable()
        override val primaryKey = PrimaryKey(user, book)

        init {
            index(false, user, updatedAt)
        }
    }

    override fun migrate() =
        SchemaUtils.create(
            User,
            AccessToken,
            Library,
            Image,
            Author,
            Book,
            Series,
            AuthorBook,
            SeriesBook,
            LibraryUser,
            ProgressLog,
            Track,
            UserBookProgress,
        )
}
