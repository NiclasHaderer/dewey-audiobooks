package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.Migration
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

class `14_RENAME_SCANNERS` : Migration() {
    override fun migrate() {
        TransactionManager.current().exec(
            """
            UPDATE library
            SET file_scanners = replace(
                replace(file_scanners, '"AudioTagScanner"', '"TagScanner"'),
                '"AudioFolderScanner"', '"FolderScanner"'
            )
            """.trimIndent(),
        )
    }
}
