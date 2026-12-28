package io.dewey.server.plugins

import io.ktor.http.ContentType
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.CompressionConfig
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.matchContentType
import io.ktor.server.plugins.compression.minimumSize

fun Application.configureCompression() {
    install(Compression) {
        // By default the plugin also inflates request bodies, without a limit, so a few MB could fill the heap.
        mode = CompressionConfig.Mode.CompressResponse
        gzip {
            // Audio and covers are compressed already.
            matchContentType(
                ContentType.Text.Html,
                ContentType.Text.CSS,
                ContentType.Text.JavaScript,
                ContentType.Application.JavaScript,
                ContentType.Application.Json,
                ContentType.Image.SVG,
            )
            minimumSize(1024)
        }
    }
}
