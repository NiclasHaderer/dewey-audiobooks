package io.dewey.server.database.access

import io.dewey.models.ImagePreview
import io.dewey.server.common.imagePreview
import io.dewey.server.database.tables.ImagePreviewTable
import io.dewey.server.database.tables.ImageTable
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.uuid.Uuid

private val imageLength = CustomFunction("length", LongColumnType(), ImageTable.image)

context(_: Transaction)
fun imageSizeBytes(id: Uuid?): Long? =
    id?.let {
        ImageTable
            .select(imageLength)
            .where { ImageTable.id eq it }
            .singleOrNull()
            ?.get(imageLength)
    }

context(_: Transaction)
fun imagePreviews(ids: Collection<Uuid?>): Map<Uuid, ImagePreview> =
    ImagePreviewTable
        .selectAll()
        .where { ImagePreviewTable.image inList ids.filterNotNull().distinct() }
        .associate {
            it[ImagePreviewTable.image].value to
                ImagePreview(it[ImagePreviewTable.width], it[ImagePreviewTable.height], it[ImagePreviewTable.blur])
        }

context(_: Transaction)
private fun imageBytes(id: Uuid): ByteArray? =
    ImageTable
        .select(ImageTable.image)
        .where { ImageTable.id eq id }
        .singleOrNull()
        ?.get(ImageTable.image)
        ?.bytes

context(_: Transaction)
private fun createImage(imageBytes: ByteArray): Uuid =
    ImageTable.insertAndGetId { it[image] = ExposedBlob(imageBytes) }.value

context(_: Transaction)
private fun addMissingPreview(
    imageID: Uuid,
    imageBytes: ByteArray,
) {
    if (imagePreviews(listOf(imageID)).isNotEmpty()) return
    val preview = imagePreview(imageBytes) ?: return
    ImagePreviewTable.insert {
        it[image] = imageID
        it[width] = preview.width
        it[height] = preview.height
        it[blur] = preview.blur
    }
}

context(_: Transaction)
fun getOrCreateImage(
    newImage: ByteArray?,
    currentImageID: Uuid?,
): Uuid? {
    if (newImage == null) return currentImageID
    val unchangedID = currentImageID?.takeIf { imageBytes(it).contentEquals(newImage) }
    return (unchangedID ?: createImage(newImage)).also { addMissingPreview(it, newImage) }
}
