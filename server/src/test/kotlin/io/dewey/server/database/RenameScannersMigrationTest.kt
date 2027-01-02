package io.dewey.server.database

import io.dewey.models.FileScanner
import io.dewey.server.DeweyTest
import io.dewey.server.database.migrations.history.`14_RENAME_SCANNERS`
import io.dewey.server.database.tables.LibraryTable
import io.dewey.server.newLibrary
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals

class RenameScannersMigrationTest : DeweyTest() {
    @Test
    fun `libraries keep their scanners under the new names`() {
        newLibrary("lib", fileScanners = scanners("AudioTagScanner", "AudioFolderScanner", "LenientFolderScanner"))

        transaction(database) { `14_RENAME_SCANNERS`().migrate() }

        val stored = transaction(database) { LibraryTable.selectAll().single()[LibraryTable.fileScanners] }
        assertEquals(scanners("TagScanner", "FolderScanner", "LenientFolderScanner"), stored)
    }

    private fun scanners(vararg names: String) = names.map { FileScanner(it) }
}
