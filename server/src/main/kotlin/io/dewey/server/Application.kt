package io.dewey.server

import io.dewey.metadata.MetadataProviderUnavailableException
import io.dewey.openapi.ktor.errors.configureStatusPages
import io.dewey.server.api.accessTokenRouting
import io.dewey.server.api.audioRouting
import io.dewey.server.api.authRoutes
import io.dewey.server.api.authorRouting
import io.dewey.server.api.bookRouting
import io.dewey.server.api.eventRouting
import io.dewey.server.api.fileSystemRouting
import io.dewey.server.api.genreRouting
import io.dewey.server.api.imageRouting
import io.dewey.server.api.jobRouting
import io.dewey.server.api.libraryRouting
import io.dewey.server.api.licenseRouting
import io.dewey.server.api.metadataAgentRouting
import io.dewey.server.api.metadataRouting
import io.dewey.server.api.narratorRouting
import io.dewey.server.api.pingRouting
import io.dewey.server.api.progressRouting
import io.dewey.server.api.scannerRouting
import io.dewey.server.api.seriesRouting
import io.dewey.server.api.sessionRouting
import io.dewey.server.api.settingsRouting
import io.dewey.server.api.versionRouting
import io.dewey.server.api.webRouting
import io.dewey.server.common.stop
import io.dewey.server.config.DeweyConfig
import io.dewey.server.database.DatabaseConnector
import io.dewey.server.database.access.keepAddingImagePreviews
import io.dewey.server.di.setupDependencyInjection
import io.dewey.server.file.scanner.LibraryImportPipeline
import io.dewey.server.file.scanner.LibraryWatcher
import io.dewey.server.plugins.auth.configureAuthentication
import io.dewey.server.plugins.configureAppCors
import io.dewey.server.plugins.configureBodyLimit
import io.dewey.server.plugins.configureCompression
import io.dewey.server.plugins.configureMonitoring
import io.dewey.server.plugins.configureOpenApi
import io.dewey.server.plugins.configurePartialContent
import io.dewey.server.plugins.configureRouting
import io.dewey.server.plugins.configureSecurityHeaders
import io.dewey.server.plugins.configureSerialization
import io.dewey.server.plugins.configureSockets
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.ktor.ext.get
import java.util.logging.LogManager

fun main() {
    // Java's image code would otherwise look for a screen, and fail or show up in the Dock
    System.setProperty("java.awt.headless", "true")
    ClassLoader.getSystemResourceAsStream("logging.properties").use { LogManager.getLogManager().readConfiguration(it) }
    KotlinLoggingConfiguration.logStartupMessage = false

    // Loaded before the server starts so a broken config fails immediately instead of on first injection
    val config = DeweyConfig.load()

    // Start the server
    embeddedServer(
        Netty,
        port = config.port,
        watchPaths = emptyList(),
        host = "0.0.0.0",
        module = { applicationModule(config) },
    ).start(wait = true)
}

fun Application.applicationModule(config: DeweyConfig) {
    setupDependencyInjection(config)
    DatabaseConnector.connect()
    plugins()
    routing()
    startBackgroundJobs()
}

fun Application.plugins() {
    configureStatusPages {
        status<MetadataProviderUnavailableException>(HttpStatusCode.BadGateway)
    }
    configureRouting()
    configureSecurityHeaders()
    configureAppCors()
    // Before the serialization, which reads the body
    configureBodyLimit()
    configureSerialization()
    configureOpenApi()
    configureCompression()
    configurePartialContent()
    configureSockets()
    configureMonitoring()
    configureAuthentication()
}

fun Application.routing() {
    routing {
        // Authentication
        authRoutes()
        accessTokenRouting()
        sessionRouting()

        // List directories
        fileSystemRouting()

        // Libraries and their resources
        libraryRouting()
        scannerRouting()
        metadataAgentRouting()

        // Library resources
        bookRouting()
        seriesRouting()
        authorRouting()
        narratorRouting()
        genreRouting()

        // Metadata for the resources
        metadataRouting()

        // Per-user listening progress and history
        progressRouting()
        settingsRouting()

        // Change events over a websocket
        eventRouting()

        jobRouting()

        // Static files
        audioRouting()
        imageRouting()

        // Routes for checking if the server is available
        pingRouting()
        versionRouting()

        // Attribution for the dependencies shipped in the jar
        licenseRouting()

        webRouting()
    }
}

fun Application.startBackgroundJobs() {
    get<LibraryWatcher>().start()
    get<LibraryImportPipeline>().start()
    get<CoroutineScope>().launch { keepAddingImagePreviews(schedule = get<DeweyConfig>().fullScanCron) }
    monitor.subscribe(ApplicationStopping) { get<CoroutineScope>().stop() }
}
