package io.dewey.auth.interactions

import io.dewey.auth.deweyAuthConfig
import io.dewey.auth.models.DeweyJWKs
import io.dewey.auth.models.JWK
import io.ktor.server.routing.RoutingContext
import java.math.BigInteger
import java.security.interfaces.RSAPublicKey
import java.util.Base64

interface DeweyJwksParams

fun RoutingContext.getJwks(params: DeweyJwksParams): DeweyJWKs {
    val config = deweyAuthConfig<Any, Any>()
    val jwks =
        config.keyPairs.map { (keyId, keyPair) ->
            val key = keyPair.public as RSAPublicKey
            JWK(kty = "RSA", use = "sig", kid = keyId, n = key.modulus.base64Url(), e = key.publicExponent.base64Url())
        }
    return DeweyJWKs(keys = jwks)
}

// RFC 7518 wants the unsigned big-endian bytes, without the sign byte toByteArray adds when the top bit is set
private fun BigInteger.base64Url(): String {
    val bytes = toByteArray()
    val unsigned = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    return Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned)
}
