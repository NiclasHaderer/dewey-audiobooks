package io.dewey.server.common.extensions

import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray

/** Reads everything, and throws [tooLarge] if that is more than [limit] bytes. */
internal suspend fun ByteReadChannel.readAtMost(
    limit: Long,
    announced: Long?,
    tooLarge: () -> Throwable,
): ByteArray {
    if (announced != null && announced > limit) throw tooLarge()
    val bytes = readBuffer(limit + 1).readByteArray()
    if (bytes.size > limit) throw tooLarge()
    // With a limit, Ktor returns what it has when the connection breaks, as if that was everything
    closedCause?.let { throw it }
    return bytes
}
