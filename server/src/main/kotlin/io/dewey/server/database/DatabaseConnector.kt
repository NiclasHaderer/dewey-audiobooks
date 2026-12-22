package io.dewey.server.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.dewey.server.common.extensions.createOwnerOnly
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.migrations.DatabaseMigrator
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.core.vendors.SQLiteDialect
import org.jetbrains.exposed.v1.core.vendors.currentDialect
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.name

const val SQLITE_BUSY_TIMEOUT_MILLIS = 5000

fun sqliteUrl(
    databaseFile: Path,
    busyTimeoutMillis: Int = SQLITE_BUSY_TIMEOUT_MILLIS,
): String =
    "jdbc:sqlite:${databaseFile.absolutePathString()}" +
        "?journal_mode=WAL" +
        "&synchronous=NORMAL" +
        "&journal_size_limit=${64 * 1024 * 1024}" +
        "&busy_timeout=$busyTimeoutMillis" +
        "&foreign_keys=ON" +
        // Negative means KiB, and it is per connection
        "&cache_size=-8000"

fun sqliteDataSource(
    databaseFile: Path,
    importThreads: Int = 4,
    busyTimeoutMillis: Int = SQLITE_BUSY_TIMEOUT_MILLIS,
): HikariDataSource {
    // SQLite gives the files it creates next to the database the permissions of the database itself
    databaseFile.createOwnerOnly()
    listOf("-wal", "-shm")
        .map { databaseFile.resolveSibling(databaseFile.name + it) }
        .filter { it.exists() }
        .forEach { it.createOwnerOnly() }
    return hikariDataSource {
        driverClassName = "org.sqlite.JDBC"
        jdbcUrl = sqliteUrl(databaseFile, busyTimeoutMillis)
        // WAL readers do not conflict with the writer, but the import workers all read concurrently and
        // would otherwise starve the Ktor handlers out of the pool.
        maximumPoolSize = 4 + importThreads
        minimumIdle = 1
        transactionIsolation = "TRANSACTION_SERIALIZABLE"
    }
}

private fun hikariDataSource(configure: HikariConfig.() -> Unit): HikariDataSource =
    HikariConfig()
        .apply {
            configure()
            isAutoCommit = false
        }.also { it.validate() }
        .let { HikariDataSource(it) }

object DatabaseConnector : KoinComponent {
    private val log = logger {}
    val config by inject<DeweyConfig>()

    private lateinit var dbInstance: Database

    fun connect() {
        dbInstance = connect(sqliteDataSource(config.sqliteFile, config.importThreads), config.sqliteFile)
    }

    fun connect(
        dataSource: javax.sql.DataSource,
        databaseFile: Path,
    ): Database {
        val database =
            Database.connect(
                dataSource,
                databaseConfig =
                    DatabaseConfig.invoke {
                        // A write that loses a race against another writer comes back as SQLITE_BUSY at once
                        // instead of going through busy_timeout, and Exposed retries with no delay by default
                        defaultMinRetryDelay = 50
                        defaultMaxRetryDelay = 500
                    },
            )

        transaction(database) {
            val dialect = currentDialect
            require(dialect is SQLiteDialect) {
                "Unsupported database dialect '${dialect.name}'. Dewey runs on SQLite."
            }
        }

        log.info { "Migrating database" }
        DatabaseMigrator().migrateDatabase()
        log.info { "Migrations done" }
        verifySchema(database, databaseFile)
        return database
    }
}
