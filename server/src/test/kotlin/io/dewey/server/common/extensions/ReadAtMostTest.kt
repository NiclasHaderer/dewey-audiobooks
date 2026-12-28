package io.dewey.server.common.extensions

import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.close
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class ReadAtMostTest {
    private class TooLarge : Exception()

    private fun read(
        channel: ByteReadChannel,
        announced: Long? = null,
    ) = runBlocking { channel.readAtMost(3, announced) { TooLarge() } }

    @Test
    fun `everything up to the limit is read`() {
        assertContentEquals(byteArrayOf(1, 2, 3), read(ByteReadChannel(byteArrayOf(1, 2, 3))))
    }

    @Test
    fun `more than the limit is refused, whether it was announced or not`() {
        assertFailsWith<TooLarge> { read(ByteReadChannel(byteArrayOf(1, 2, 3, 4))) }
        assertFailsWith<TooLarge> { read(ByteReadChannel(byteArrayOf()), announced = 4) }
    }

    @Test
    fun `data that is cut off is not taken for everything`() {
        val channel = ByteChannel()
        runBlocking {
            channel.writeFully(byteArrayOf(1, 2))
            channel.flush()
        }
        channel.close(IOException("cut off"))

        assertFailsWith<IOException> { read(channel) }
    }
}
