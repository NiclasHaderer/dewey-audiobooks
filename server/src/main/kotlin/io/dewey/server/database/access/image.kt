package io.dewey.server.database.access

import com.cronutils.model.Cron
import io.dewey.models.ImagePreview
import io.dewey.server.common.extensions.untilNextExecution
import io.dewey.server.common.imagePreview
import io.dewey.server.database.tables.ImagePreviewTable
import io.dewey.server.database.tables.ImageTable
import io.github.oshai.kotlinlogging.KotlinLogging.logger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.intLiteral
import org.jetbrains.exposed.v1.core.neq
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

private val imagesAdded = Channel<Unit>(Channel.CONFLATED)

// Marks an image that cannot be decoded, so it is not tried again on every run
private val noPreview = ImagePreview(width = 0, height = 0, blur = "")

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
        .where {
            (ImagePreviewTable.image inList ids.filterNotNull().distinct()) and
                (ImagePreviewTable.blur neq noPreview.blur)
        }.associate {
            it[ImagePreviewTable.image].value to
                ImagePreview(it[ImagePreviewTable.width], it[ImagePreviewTable.height], it[ImagePreviewTable.blur])
        }

/**
 * Adds the preview to every image that has none: right away, whenever images were added and on [schedule], until it is
 * cancelled.
 */
suspend fun keepAddingImagePreviews(schedule: Cron) {
    while (true) {
        logFailure("Could not look for images without a preview") { addMissingImagePreviews() }
        withTimeoutOrNull(schedule.untilNextExecution()) { imagesAdded.receive() }
    }
}

private suspend fun addMissingImagePreviews() {
    val ids =
        transaction {
            ImageTable
                .select(ImageTable.id)
                .where { ImageTable.id notInSubQuery ImagePreviewTable.select(ImagePreviewTable.image) }
                .map { it[ImageTable.id].value }
        }
    // A failure only costs this one image its preview, and only until the next run
    for (id in ids) logFailure("Could not add the preview of image $id") { addImagePreview(id) }
}

private suspend fun addImagePreview(id: Uuid) {
    val bytes = transaction { imageBytes(id) } ?: return
    // Outside of a transaction, because decoding takes a while and SQLite allows a single writer
    val preview = imagePreview(bytes) ?: noPreview
    transaction { savePreview(id, preview) }
}

private suspend fun logFailure(
    message: String,
    block: suspend () -> Unit,
) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.warn(e) { message }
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
                imagesAdded.trySend(Unit)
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
