package io.dewey.server.file.analyzer.impl

import io.dewey.server.common.MAX_IMAGE_BYTES
import io.dewey.server.common.imageContentType
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readAttributes
import kotlin.io.path.readBytes

private val COVER_NAMES = listOf("cover", "folder")
private val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

private const val IMAGES_KEPT = 4

private val log = logger {}

/** The image of a book that lies next to its files, or next to the folders of its discs. */
internal fun coverIn(folder: Path): ByteArray? =
    readable(folder) { listDirectoryEntries() }
        .orEmpty()
        .filter { it.nameWithoutExtension.lowercase() in COVER_NAMES && it.extension.lowercase() in COVER_EXTENSIONS }
        .sortedWith(compareBy({ COVER_NAMES.indexOf(it.nameWithoutExtension.lowercase()) }, { it.name }))
        .firstNotNullOfOrNull { readable(it, ::readImage) }
        ?: if (discNumber(folder.name) != null) coverIn(folder.parent) else null

private data class ImageFile(
    val path: Path,
    val lastModified: FileTime,
    val size: Long,
)

// Every file of a book asks for the same cover, and loading it each time is slow on a network drive
private val lastImages =
    object : LinkedHashMap<ImageFile, ByteArray>() {
        override fun removeEldestEntry(eldest: Map.Entry<ImageFile, ByteArray>) = size > IMAGES_KEPT
    }

private fun readImage(path: Path): ByteArray? {
    // A link could lead to a file outside of the library
    val attributes = path.readAttributes<BasicFileAttributes>(LinkOption.NOFOLLOW_LINKS)
    if (!attributes.isRegularFile || attributes.size() > MAX_IMAGE_BYTES) return null
    val file = ImageFile(path, attributes.lastModifiedTime(), attributes.size())
    return synchronized(lastImages) {
        lastImages[file]
            ?: path.readBytes().takeIf { imageContentType(it) != null }?.also { lastImages[file] = it }
    }
}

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
