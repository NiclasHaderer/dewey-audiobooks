package io.dewey.server.plugins

import io.dewey.openapi.ktor.RouteParamsKey
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.request.contentLength
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

/** Marks a route whose body may carry an image as a base64 data URL. */
interface TakesImage

private const val MAX_BODY_BYTES = 1024L * 1024

// The 16 MiB an image may have, a third more for base64, and room for the other fields
private const val MAX_IMAGE_BODY_BYTES = 24L * 1024 * 1024

private val BodyLimit =
    createApplicationPlugin("BodyLimit") {
        onCallReceive { call ->
            val limit =
                if (call.attributes.getOrNull(RouteParamsKey) is TakesImage) MAX_IMAGE_BODY_BYTES else MAX_BODY_BYTES
            transformBody { channel ->
                // A WebSocket reads its connection as a raw channel, which has no end to wait for
                if (requestedType?.type == ByteReadChannel::class) return@transformBody channel
                val announced = call.request.contentLength()
                if (announced != null && announced > limit) throw ErrorResponse.payloadTooLarge(limit)
                // The JSON decoder holds the whole body in memory anyway, so nothing is lost by reading it here
                val body = channel.readRemaining(limit + 1).readByteArray()
                if (body.size > limit) throw ErrorResponse.payloadTooLarge(limit)
                ByteReadChannel(body)
            }
        }
    }

fun Application.configureBodyLimit() {
    install(BodyLimit)
}
