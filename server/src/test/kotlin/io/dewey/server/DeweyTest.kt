package io.dewey.server

import com.zaxxer.hikari.HikariDataSource
import io.dewey.metadata.MetadataAgents
import io.dewey.server.common.stop
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.DatabaseConnector
import io.dewey.server.database.sqliteDataSource
import io.dewey.server.di.deweyModule
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform.getKoin
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

abstract class DeweyTest {
    protected lateinit var dataDir: Path
        private set

    protected lateinit var config: DeweyConfig
        private set

    protected lateinit var database: Database
        private set

    private lateinit var dataSource: HikariDataSource

    protected open fun configure(dataDir: Path) = DeweyConfig(dataDir = dataDir, allowNewSignups = true)

    @BeforeTest
    fun startApplication() {
        dataDir = createTempDirectory("dewey-test")
        config = configure(dataDir)
        // No agents by default, so nothing a test creates is auto-matched against the real metadata providers
        startKoin { modules(deweyModule(config), module { single { MetadataAgents(emptyList()) } }) }

        dataSource = sqliteDataSource(config.sqliteFile, config.importThreads, busyTimeoutMillis = 500)
        database = DatabaseConnector.connect(dataSource, config.sqliteFile)
    }

    @AfterTest
    fun stopApplication() {
        getKoin().get<CoroutineScope>().stop()
        TransactionManager.closeAndUnregister(database)
        dataSource.close()
        stopKoin()
        dataDir.toFile().deleteRecursively()
    }
}
