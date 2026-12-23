package io.dewey.server.database.access

import io.dewey.models.ImagePreview
import io.dewey.server.common.imagePreview
import io.dewey.server.database.tables.ImagePreviewTable
import io.dewey.server.database.tables.ImageTable
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.channels.Channel
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.intLiteral
import org.jetbrains.exposed.v1.core.notInSubQuery
import org.jetbrains.exposed.v1.core.statements.StatementInterceptor
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

private val log = logger {}

private val imageLength = CustomFunction("length", LongColumnType(), ImageTable.image)

private val newImages = Channel<Uuid>(Channel.UNLIMITED)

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

/** Adds the preview to every image that has none, and then to each new one until it is cancelled. */
suspend fun keepAddingImagePreviews() {
    addMissingImagePreviews()
    for (id in newImages) addImagePreview(id)
}

suspend fun addMissingImagePreviews() {
    val ids =
        transaction {
            ImageTable
                .select(ImageTable.id)
                .where { ImageTable.id notInSubQuery ImagePreviewTable.select(ImagePreviewTable.image) }
                .map { it[ImageTable.id].value }
        }
    for (id in ids) addImagePreview(id)
}

// A failure only costs this one image its preview, and only until the next start
private suspend fun addImagePreview(id: Uuid) {
    try {
        val bytes = transaction { imageBytes(id) } ?: return
        // Outside of a transaction, because decoding takes a while and SQLite allows a single writer
        val preview = imagePreview(bytes) ?: return
        transaction { savePreview(id, preview) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.warn(e) { "Could not add the preview of image $id" }
    }
}

// Selects the id, so nothing is stored for an image that was deleted in the meantime
context(_: Transaction)
private fun savePreview(
    id: Uuid,
    preview: ImagePreview,
) = with(ImagePreviewTable) {
    insertIgnore(
        ImageTable
            .select(
                ImageTable.id,
                intLiteral(preview.width),
                intLiteral(preview.height),
                stringLiteral(preview.blur),
            ).where { ImageTable.id eq id },
        columns = listOf(image, width, height, blur),
    )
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
    val id = ImageTable.insertAndGetId { it[image] = ExposedBlob(imageBytes) }.value
    TransactionManager.current().registerInterceptor(
        object : StatementInterceptor {
            override fun afterCommit(transaction: Transaction) {
                newImages.trySend(id)
            }
        },
    )
    return id
}

context(_: Transaction)
fun getOrCreateImage(
    newImage: ByteArray?,
    currentImageID: Uuid?,
): Uuid? {
    if (newImage == null) return currentImageID
    val currentBytes = currentImageID?.let { imageBytes(it) }
    return if (currentBytes?.contentEquals(newImage) == true) currentImageID else createImage(newImage)
}
