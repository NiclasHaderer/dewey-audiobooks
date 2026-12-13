package io.dewey.server.plugins.auth

import java.math.BigInteger
import java.nio.file.Path
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.HexFormat
import kotlin.io.path.readText
import kotlin.io.path.writeText

// The key file holds the private key as PKCS#1 (RSA PRIVATE KEY) followed by the public key, which is what existing
// installs have on disk. The JDK only speaks PKCS#8, which is the PKCS#1 structure inside a DER envelope that names
// the algorithm, so that envelope is added when reading and stripped when writing.
private val pkcs8Version = byteArrayOf(0x02, 0x01, 0x00)
private val rsaAlgorithmIdentifier = HexFormat.of().parseHex("300d06092a864886f70d0101010500")

private fun createKeyPair(jwtKeyFile: Path): KeyPair {
    val kpg = KeyPairGenerator.getInstance("RSA")
    kpg.initialize(2048, SecureRandom())
    val kp = kpg.generateKeyPair()
    jwtKeyFile.writeText(pem("RSA PRIVATE KEY", pkcs1(kp.private.encoded)) + pem("PUBLIC KEY", kp.public.encoded))
    return kp
}

fun getOrCreateKeyPair(path: Path): KeyPair =
    try {
        val pkcs1 =
            Base64.getMimeDecoder().decode(
                path
                    .readText()
                    .substringAfter("-----BEGIN RSA PRIVATE KEY-----")
                    .substringBefore("-----END RSA PRIVATE KEY-----"),
            )
        val pkcs8 = der(0x30, pkcs8Version + rsaAlgorithmIdentifier + der(0x04, pkcs1))
        val factory = KeyFactory.getInstance("RSA")
        val private = factory.generatePrivate(PKCS8EncodedKeySpec(pkcs8)) as RSAPrivateCrtKey
        KeyPair(factory.generatePublic(RSAPublicKeySpec(private.modulus, private.publicExponent)), private)
    } catch (e: Exception) {
        createKeyPair(path)
    }

private fun pkcs1(pkcs8: ByteArray): ByteArray {
    val envelope = contentRange(pkcs8, 0)
    val octetString = envelope.first + pkcs8Version.size + rsaAlgorithmIdentifier.size
    check(pkcs8[octetString] == 0x04.toByte()) { "Unexpected PKCS#8 layout for an RSA key" }
    return pkcs8.sliceArray(contentRange(pkcs8, octetString))
}

private fun contentRange(
    der: ByteArray,
    offset: Int,
): IntRange {
    val first = der[offset + 1].toInt() and 0xff
    if (first < 0x80) return offset + 2 until offset + 2 + first
    val lengthBytes = first and 0x7f
    val length = (0 until lengthBytes).fold(0) { acc, i -> (acc shl 8) or (der[offset + 2 + i].toInt() and 0xff) }
    return offset + 2 + lengthBytes until offset + 2 + lengthBytes + length
}

private fun der(
    tag: Int,
    content: ByteArray,
): ByteArray {
    val length =
        if (content.size < 0x80) {
            byteArrayOf(content.size.toByte())
        } else {
            val bytes = BigInteger.valueOf(content.size.toLong()).toByteArray().dropWhile { it == 0.toByte() }
            byteArrayOf((0x80 or bytes.size).toByte()) + bytes
        }
    return byteArrayOf(tag.toByte()) + length + content
}

private fun pem(
    type: String,
    der: ByteArray,
): String {
    val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der)
    return "-----BEGIN $type-----\n$body\n-----END $type-----\n"
}
