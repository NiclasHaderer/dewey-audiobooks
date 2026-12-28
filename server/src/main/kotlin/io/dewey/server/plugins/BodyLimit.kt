package io.dewey.server.plugins

import io.dewey.openapi.ktor.RouteParamsKey
import io.dewey.openapi.ktor.errors.ErrorResponse
import io.dewey.server.common.MAX_IMAGE_BYTES
import io.dewey.server.common.extensions.readAtMost
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.request.contentLength
import io.ktor.utils.io.ByteReadChannel

interface TakesImage

private const val MAX_UPLOAD_BYTES = 1024L * 1024

// An image is a third larger as base64, and the other fields need room as well
private const val MAX_IMAGE_UPLOAD_BYTES = MAX_IMAGE_BYTES * 3L / 2

private val BodyLimit =
    createApplicationPlugin("BodyLimit") {
        onCallReceive { call ->
            val takesImage = call.attributes.getOrNull(RouteParamsKey) is TakesImage
            val limit = if (takesImage) MAX_IMAGE_UPLOAD_BYTES else MAX_UPLOAD_BYTES
            transformBody { channel ->
                // A WebSocket reads its connection as a raw channel, which has no end to wait for
                if (requestedType?.type == ByteReadChannel::class) return@transformBody channel
                // The JSON decoder holds the whole body in memory anyway
                ByteReadChannel(
                    channel.readAtMost(limit, call.request.contentLength()) { ErrorResponse.payloadTooLarge(limit) },
                )
            }
        }
    }

fun Application.configureBodyLimit() {
    install(BodyLimit)
}
