package io.dewey.server.database

import io.dewey.server.database.tables.AccessTokenTable
import io.dewey.server.database.tables.AuthorBookTable
import io.dewey.server.database.tables.AuthorTable
import io.dewey.server.database.tables.BookTable
import io.dewey.server.database.tables.ImageTable
import io.dewey.server.database.tables.LibraryTable
import io.dewey.server.database.tables.LibraryUserTable
import io.dewey.server.database.tables.ListeningSessionTable
import io.dewey.server.database.tables.SeriesBookTable
import io.dewey.server.database.tables.SeriesTable
import io.dewey.server.database.tables.ServerSettingsTable
import io.dewey.server.database.tables.SessionTable
import io.dewey.server.database.tables.TrackTable
import io.dewey.server.database.tables.UserBookProgressTable
import io.dewey.server.database.tables.UserBookRatingTable
import io.dewey.server.database.tables.UserSettingsTable
import io.dewey.server.database.tables.UserTable
import org.jetbrains.exposed.v1.core.Table

// The schema check at startup only compares the tables listed here against the database file
val DEWEY_TABLES: Array<Table> =
    arrayOf(
        AccessTokenTable,
        AuthorTable,
        AuthorBookTable,
        BookTable,
        ImageTable,
        LibraryTable,
        LibraryUserTable,
        ListeningSessionTable,
        SeriesTable,
        SeriesBookTable,
        ServerSettingsTable,
        SessionTable,
        TrackTable,
        UserTable,
        UserBookProgressTable,
        UserBookRatingTable,
        UserSettingsTable,
    )
