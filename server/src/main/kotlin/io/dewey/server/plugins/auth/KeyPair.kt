package io.dewey.server.plugins.auth

import io.dewey.server.common.extensions.createOwnerOnly
import java.nio.file.Path
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.writeText

private fun createKeyPair(jwtKeyFile: Path): KeyPair {
    val kpg = KeyPairGenerator.getInstance("RSA")
    kpg.initialize(2048, SecureRandom())
    val kp = kpg.generateKeyPair()
    val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(kp.private.encoded)
    jwtKeyFile.createOwnerOnly()
    jwtKeyFile.writeText("-----BEGIN PRIVATE KEY-----\n$body\n-----END PRIVATE KEY-----\n")
    return kp
}

fun getOrCreateKeyPair(path: Path): KeyPair =
    try {
        if (path.exists()) path.createOwnerOnly()
        val pkcs8 = Base64.getDecoder().decode(path.readLines().filterNot { it.startsWith("-----") }.joinToString(""))
        val factory = KeyFactory.getInstance("RSA")
        val private = factory.generatePrivate(PKCS8EncodedKeySpec(pkcs8)) as RSAPrivateCrtKey
        KeyPair(factory.generatePublic(RSAPublicKeySpec(private.modulus, private.publicExponent)), private)
    } catch (e: Exception) {
        createKeyPair(path)
    }
