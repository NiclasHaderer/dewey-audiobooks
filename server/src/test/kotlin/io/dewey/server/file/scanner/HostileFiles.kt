package io.dewey.server.file.scanner

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

private val realMp3: Path =
    generateSequence(Path.of("").toAbsolutePath()) { it.parent }
        .map { it.resolve("test-resources") }
        .first { it.isDirectory() }
        .resolve("Terry Pratchett/Good Omens/Good Omens.mp3")

fun int(value: Long): ByteArray = ByteBuffer.allocate(4).putInt(value.toInt()).array()

private fun frame(
    id: String,
    body: ByteArray,
) = id.toByteArray() + int(body.size.toLong()) + ByteArray(2) + body

fun text(
    id: String,
    value: String,
) = frame(id, byteArrayOf(0) + value.toByteArray(Charsets.ISO_8859_1))

fun userText(
    key: String,
    value: String,
) = frame("TXXX", byteArrayOf(0) + key.toByteArray() + 0 + value.toByteArray())

fun picture(bytes: ByteArray) = frame("APIC", byteArrayOf(0) + "image/png".toByteArray() + 0 + 3 + 0 + bytes)

/** A mp3 whose first ID3v2.3 tag holds exactly [frames], with or without real audio behind it. */
fun hostileMp3(
    target: Path,
    vararg frames: ByteArray,
    audio: Boolean = true,
): Path {
    val body = ByteArrayOutputStream().apply { frames.forEach(::write) }.toByteArray()
    val size = body.size
    val header =
        "ID3".toByteArray() + byteArrayOf(3, 0, 0) +
            byteArrayOf(
                (size shr 21 and 0x7f).toByte(),
                (size shr 14 and 0x7f).toByte(),
                (size shr 7 and 0x7f).toByte(),
                (size and 0x7f).toByte(),
            )
    target.createParentDirectories()
    target.writeBytes(header + body + if (audio) realMp3.readBytes() else ByteArray(0))
    return target.also { it.toFile().setLastModified(System.currentTimeMillis() - 60_000) }
}

private fun littleEndian(value: Int) =
    ByteBuffer
        .allocate(4)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putInt(value)
        .array()

/** A FLAC file without audio that holds exactly [comments], each spelled `KEY=value`. */
fun hostileFlac(
    target: Path,
    comments: List<String>,
): Path {
    val block = ByteArrayOutputStream()
    block.write(littleEndian(0) + littleEndian(comments.size))
    comments.forEach { comment -> comment.toByteArray().let { block.write(littleEndian(it.size) + it) } }
    val size = block.size()
    val streamInfo = ByteArray(34).also { byteArrayOf(16, 0, 16).copyInto(it) }
    byteArrayOf(0x0A, 0xC4.toByte(), 0x42).copyInto(streamInfo, 10)
    target.createParentDirectories()
    target.writeBytes(
        "fLaC".toByteArray() + byteArrayOf(0, 0, 0, 34) + streamInfo +
            byteArrayOf(0x84.toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()) +
            block.toByteArray(),
    )
    return target.also { it.toFile().setLastModified(System.currentTimeMillis() - 60_000) }
}
