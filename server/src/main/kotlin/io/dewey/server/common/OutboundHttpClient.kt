package io.dewey.server.common

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import io.ktor.client.plugins.HttpTimeout

internal fun outboundHttpClient(configure: HttpClientConfig<OkHttpConfig>.() -> Unit = {}) =
    HttpClient(OkHttp) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            // Some hosts answer a request they do not like by leaving the connection open without a body
            socketTimeoutMillis = 15_000
            requestTimeoutMillis = 30_000
        }
        configure()
    }
