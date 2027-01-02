package io.dewey.server.database.migrations

import io.dewey.server.database.migrations.history.`01_SCHEMA`
import io.dewey.server.database.migrations.history.`02_ADD_USER_SETTINGS`
import io.dewey.server.database.migrations.history.`03_ADD_TRACK_SIZE`
import io.dewey.server.database.migrations.history.`04_ADD_USER_RATING`
import io.dewey.server.database.migrations.history.`05_ADD_CREATED_AT`
import io.dewey.server.database.migrations.history.`06_ADD_SESSION`
import io.dewey.server.database.migrations.history.`07_ADD_IMAGE_SIZE_AND_BLUR`
import io.dewey.server.database.migrations.history.`08_ADD_SERVER_SETTINGS`
import io.dewey.server.database.migrations.history.`09_ADD_LISTENING_SESSION`
import io.dewey.server.database.migrations.history.`10_ADD_CONTINUE_LISTENING_WEEKS`
import io.dewey.server.database.migrations.history.`11_ADD_ALLOW_NEW_SIGNUPS`
import io.dewey.server.database.migrations.history.`12_ADD_AUTO_SLEEP`
import io.dewey.server.database.migrations.history.`13_ADD_DISC_NR`
import io.dewey.server.database.migrations.history.`14_RENAME_SCANNERS`
import io.dewey.server.database.migrations.history.`15_ADD_SLEEP_RESET`
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.time.Clock
import kotlin.time.Instant

private data class DatabaseVersion(
    val version: Int,
    val name: String,
    private val migration: Migration,
) {
    private val log = logger {}

    override fun toString(): String = "Version $version '$name'"

    fun migrate() {
        try {
            transaction {
                log.info { "Applying migration ${this@DatabaseVersion}" }
                migration.migrate()
                SchemaTrackerTable.insert {
                    it[appliedAt] = Clock.System.now()
                    it[version] = this@DatabaseVersion.version
                }
            }
        } catch (e: Exception) {
            log.error(e) { "Error while applying migration ${this@DatabaseVersion}" }
            throw e
        }
    }
}

class DatabaseMigrator {
    private val log = logger {}
    private val classNameMatcher = "(\\d+)_(.*)".toRegex()

    private val databaseVersions: List<DatabaseVersion> by lazy {
        val versions =
            listOf(
                `01_SCHEMA`(),
                `02_ADD_USER_SETTINGS`(),
                `03_ADD_TRACK_SIZE`(),
                `04_ADD_USER_RATING`(),
                `05_ADD_CREATED_AT`(),
                `06_ADD_SESSION`(),
                `07_ADD_IMAGE_SIZE_AND_BLUR`(),
                `08_ADD_SERVER_SETTINGS`(),
                `09_ADD_LISTENING_SESSION`(),
                `10_ADD_CONTINUE_LISTENING_WEEKS`(),
                `11_ADD_ALLOW_NEW_SIGNUPS`(),
                `12_ADD_AUTO_SLEEP`(),
                `13_ADD_DISC_NR`(),
                `14_RENAME_SCANNERS`(),
                `15_ADD_SLEEP_RESET`(),
            ).map {
                val versionMatch =
                    classNameMatcher.matchEntire(it.javaClass.simpleName)
                        ?: error(
                            "Migration class ${it.javaClass.name} does not match the '<version>_<name>' pattern",
                        )
                val version = versionMatch.groupValues[1].toInt()
                val name = versionMatch.groupValues[2]
                DatabaseVersion(version, name, it)
            }.sortedBy { it.version }

        val duplicates = versions.groupBy { it.version }.filterValues { it.size > 1 }.keys
        check(duplicates.isEmpty()) { "Duplicate migration versions: $duplicates" }
        versions
    }

    val latestVersion: Int
        get() = databaseVersions.lastOrNull()?.version ?: 0

    private val latestAppliedVersion by lazy {
        transaction {
            SchemaTrackerTable
                .selectAll()
                .orderBy(SchemaTrackerTable.version to SortOrder.DESC)
                .firstOrNull()
                ?.get(SchemaTrackerTable.version) ?: -1
        }
    }

    fun migrateDatabase() {
        transaction { SchemaUtils.create(SchemaTrackerTable) }
        migrateTo(latestAppliedVersion)
    }

    private fun migrateTo(latestDbVersion: Int) {
        val latestMigrationVersion = databaseVersions.last().version
        if (latestDbVersion > latestMigrationVersion) {
            log.error {
                "Database version $latestDbVersion is newer than the latest known migration $latestMigrationVersion"
            }
            throw IllegalStateException(
                "The database is at version $latestDbVersion, but this Dewey build only knows migrations up to " +
                    "$latestMigrationVersion. It was probably used by a newer Dewey version. " +
                    "Downgrading is not supported, refusing to start.",
            )
        }

        if (latestDbVersion == latestMigrationVersion) {
            log.info { "Database is up to date" }
            return
        }

        databaseVersions.forEach {
            if (it.version <= latestDbVersion) {
                log.info { "Skipping $it, because it was already applied" }
            } else {
                it.migrate()
            }
        }
    }
}
