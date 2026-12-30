package io.dewey.server.database.access

import io.dewey.models.Image
import io.dewey.server.common.imagePreview
import io.dewey.server.database.tables.ImageTable
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.select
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
fun images(ids: Collection<Uuid?>): Map<Uuid, Image> =
    ImageTable
        .select(ImageTable.id, ImageTable.width, ImageTable.height, ImageTable.blur)
        .where { ImageTable.id inList ids.filterNotNull().distinct() }
        .associate {
            val id = it[ImageTable.id].value
            id to Image(id, it[ImageTable.width], it[ImageTable.height], it[ImageTable.blur])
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
private fun createImage(imageBytes: ByteArray): Uuid {
    val preview = imagePreview(imageBytes)
    return ImageTable
        .insertAndGetId {
            it[image] = ExposedBlob(imageBytes)
            it[width] = preview?.width
            it[height] = preview?.height
            it[blur] = preview?.blur
        }.value
}

context(_: Transaction)
fun getOrCreateImage(
    newImage: ByteArray?,
    currentImageID: Uuid?,
): Uuid? {
    if (newImage == null) return currentImageID
    val unchangedID = currentImageID?.takeIf { imageBytes(it).contentEquals(newImage) }
    return unchangedID ?: createImage(newImage)
}
