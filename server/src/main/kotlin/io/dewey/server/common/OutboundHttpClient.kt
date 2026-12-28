package io.dewey.server.common

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import io.ktor.client.plugins.HttpTimeout
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

/** Reaches only public addresses, also after a redirect, unless [dns] allows others. */
internal fun outboundHttpClient(
    dns: Dns = PublicDns(),
    configure: HttpClientConfig<OkHttpConfig>.() -> Unit = {},
) = HttpClient(OkHttp) {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        // Some hosts answer a request they do not like by leaving the connection open without a body
        socketTimeoutMillis = 15_000
        requestTimeoutMillis = 30_000
    }
    engine {
        config {
            dns(dns)
            // OkHttp does not look up a host that already is an address
            addInterceptor { chain ->
                dns.lookup(chain.request().url.host)
                chain.proceed(chain.request())
            }
        }
    }
    configure()
}

internal class PublicDns(
    private val resolve: (host: String) -> List<InetAddress> = Dns.SYSTEM::lookup,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = resolve(hostname)
        if (addresses.any { it.isPrivate() }) throw UnknownHostException("$hostname is private")
        return addresses
    }
}

private fun InetAddress.isPrivate(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return true
    }
    val bytes = address
    return when (bytes.size) {
        // 100.64.0.0/10 carrier grade NAT, and 0.0.0.0/8 "this network"
        4 -> (bytes[0].toInt() and 0xFF == 100 && (bytes[1].toInt() and 0xC0) == 64) || bytes[0].toInt() == 0

        // fc00::/7 unique local addresses, which isSiteLocalAddress does not cover
        16 -> (bytes[0].toInt() and 0xFE) == 0xFC

        else -> false
    }
}
