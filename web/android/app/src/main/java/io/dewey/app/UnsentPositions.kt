package io.dewey.app

import kotlinx.serialization.Serializable
import java.io.File

// The positions the server does not have yet, in one file per book. They are not kept with the download, because they
// have to outlive it, and most books are not downloaded.
class UnsentPositions(
    private val dir: File,
) {
    @Serializable
    data class Entry(
        val libraryId: String,
        val progress: PlayStates.Progress,
    )

    fun bookIds(): List<String> =
        dir
            .listFiles()
            .orEmpty()
            .filter { it.extension == "json" }
            .map { it.nameWithoutExtension }

    // A file that cannot be read counts as none, so it holds up no other book and the next save replaces it.
    fun read(bookId: String): Entry? =
        runCatching { appJson.decodeFromString<Entry>(file(bookId).readText()) }.getOrNull()

    fun write(
        bookId: String,
        entry: Entry,
    ) {
        dir.mkdirs()
        BookFolders.write(dir, file(bookId).name, appJson.encodeToString(entry))
    }

    fun remove(bookId: String) {
        file(bookId).delete()
    }

    fun clear() {
        dir.deleteRecursively()
    }

    private fun file(bookId: String) = BookFolders.file(dir, "$bookId.json")
}
