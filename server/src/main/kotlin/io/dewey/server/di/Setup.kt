package io.dewey.server.di

import io.dewey.metadata.MetadataAgents
import io.dewey.metadata.audible.AudibleMetadataAgent
import io.dewey.metadata.audiobookdb.AudiobookDbMetadataAgent
import io.dewey.server.common.ImageDownloader
import io.dewey.server.common.backgroundScope
import io.dewey.server.config.DeweyConfig
import io.dewey.server.events.ChangeEvents
import io.dewey.server.file.TrackManager
import io.dewey.server.file.analyzer.AudioFileAnalyzers
import io.dewey.server.file.analyzer.impl.AudioFolderScanner
import io.dewey.server.file.analyzer.impl.AudioTagScanner
import io.dewey.server.file.analyzer.impl.LenientFolderScanner
import io.dewey.server.file.scanner.LibraryCleanup
import io.dewey.server.file.scanner.LibraryImportPipeline
import io.dewey.server.file.scanner.LibraryRoots
import io.dewey.server.file.scanner.LibraryWatcher
import io.dewey.server.jobqueue.BatchLimits
import io.dewey.server.jobqueue.JobQueue
import io.dewey.server.repositories.AccessTokenRepository
import io.dewey.server.repositories.AccessTokenRepositoryImpl
import io.dewey.server.repositories.AuthorRepository
import io.dewey.server.repositories.AuthorServiceImpl
import io.dewey.server.repositories.BookRepository
import io.dewey.server.repositories.BookRepositoryImpl
import io.dewey.server.repositories.GenreRepository
import io.dewey.server.repositories.GenreRepositoryImpl
import io.dewey.server.repositories.LibraryRepository
import io.dewey.server.repositories.LibraryRepositoryImpl
import io.dewey.server.repositories.NarratorRepository
import io.dewey.server.repositories.NarratorRepositoryImpl
import io.dewey.server.repositories.ProgressRepository
import io.dewey.server.repositories.ProgressRepositoryImpl
import io.dewey.server.repositories.SeriesRepository
import io.dewey.server.repositories.SeriesRepositoryImpl
import io.dewey.server.repositories.ServerSettingsRepository
import io.dewey.server.repositories.ServerSettingsRepositoryImpl
import io.dewey.server.repositories.SessionRepository
import io.dewey.server.repositories.SessionRepositoryImpl
import io.dewey.server.repositories.SettingsRepository
import io.dewey.server.repositories.SettingsRepositoryImpl
import io.dewey.server.schedules.AutoMatcher
import io.dewey.server.schedules.ScanSchedule
import org.koin.core.context.startKoin
import org.koin.dsl.module
import kotlin.time.Duration.Companion.milliseconds

fun deweyModule(config: DeweyConfig) =
    module {
        single { config }
        single<MetadataAgents> {
            MetadataAgents(listOf(AudibleMetadataAgent(), AudiobookDbMetadataAgent()))
        }
        single<AudioFileAnalyzers> {
            AudioFileAnalyzers(listOf(AudioTagScanner(), AudioFolderScanner(), LenientFolderScanner()))
        }
        single { ImageDownloader() }
        single { LibraryRoots() }
        single { LibraryCleanup() }
        single { TrackManager() }
        // Everything the server runs in the background, so a shutdown stops all of it at once
        single { backgroundScope() }
        single { JobQueue(get(), BatchLimits(quiet = config.batchQuietMillis.milliseconds)) }
        single<LibraryImportPipeline> { LibraryImportPipeline() }
        single { LibraryWatcher() }
        single<BookRepository> { BookRepositoryImpl() }
        single<AuthorRepository> { AuthorServiceImpl() }
        single<SeriesRepository> { SeriesRepositoryImpl() }
        single<NarratorRepository> { NarratorRepositoryImpl() }
        single<GenreRepository> { GenreRepositoryImpl() }
        single<LibraryRepository> { LibraryRepositoryImpl() }
        single<ProgressRepository> { ProgressRepositoryImpl() }
        single<AccessTokenRepository> { AccessTokenRepositoryImpl() }
        single<SessionRepository> { SessionRepositoryImpl() }
        single<SettingsRepository> { SettingsRepositoryImpl() }
        single<ServerSettingsRepository> { ServerSettingsRepositoryImpl() }
        single { AutoMatcher() }
        single { ScanSchedule() }
        single { ChangeEvents() }
    }

fun setupDependencyInjection(config: DeweyConfig) {
    startKoin {
        modules(deweyModule(config))
    }
}
