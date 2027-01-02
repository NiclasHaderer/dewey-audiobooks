package io.dewey.server.file.analyzer.impl

import io.dewey.server.common.MAX_IMAGE_BYTES
import io.dewey.server.common.imageContentType
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import java.nio.file.LinkOption
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.fileSize
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readBytes

private val COVER_NAMES = listOf("cover", "folder")
private val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

private val log = logger {}

/** The image of a book that lies next to its files, or next to the folders of its discs. */
internal fun coverIn(folder: Path): ByteArray? =
    readable(folder) { listDirectoryEntries() }
        .orEmpty()
        .filter { it.nameWithoutExtension.lowercase() in COVER_NAMES && it.extension.lowercase() in COVER_EXTENSIONS }
        .sortedWith(compareBy({ COVER_NAMES.indexOf(it.nameWithoutExtension.lowercase()) }, { it.name }))
        // A link could lead to a file outside of the library
        .filter { it.isRegularFile(LinkOption.NOFOLLOW_LINKS) }
        .firstNotNullOfOrNull { file ->
            readable(file) { if (fileSize() <= MAX_IMAGE_BYTES) readBytes() else null }
                ?.takeIf { imageContentType(it) != null }
        }
        ?: if (discNumber(folder.name) != null) coverIn(folder.parent) else null

// A book is worth importing without its cover
private fun <T> readable(
    path: Path,
    read: Path.() -> T,
): T? =
    try {
        path.read()
    } catch (e: Exception) {
        log.warn(e) { "Could not read '$path' while looking for a cover" }
        null
    }
