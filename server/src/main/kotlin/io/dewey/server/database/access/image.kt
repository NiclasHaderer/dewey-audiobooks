package io.dewey.server.database.access

import io.dewey.server.database.tables.ImageTable
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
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
private fun createImage(imageBytes: ByteArray): Uuid =
    ImageTable.insertAndGetId { it[image] = ExposedBlob(imageBytes) }.value

context(_: Transaction)
fun getOrCreateImage(
    newImage: ByteArray?,
    currentImageID: Uuid?,
): Uuid? {
    if (newImage == null) return currentImageID
    val currentBytes =
        currentImageID?.let { id ->
            ImageTable
                .select(ImageTable.image)
                .where { ImageTable.id eq id }
                .singleOrNull()
                ?.get(ImageTable.image)
                ?.bytes
        }
    return if (currentBytes?.contentEquals(newImage) == true) currentImageID else createImage(newImage)
}
