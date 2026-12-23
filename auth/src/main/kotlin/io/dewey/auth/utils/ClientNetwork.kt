package io.dewey.auth.utils

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import java.net.Inet6Address
import java.net.InetAddress

// Each proxy appends the address that called it, so the client can make up all but the last [trustedProxies] entries
internal fun ApplicationCall.clientNetwork(trustedProxies: Int): String {
    val forwarded =
        request.headers
            .getAll(HttpHeaders.XForwardedFor)
            .orEmpty()
            .flatMap { it.split(',') }
    return networkOf(forwarded.getOrNull(forwarded.size - trustedProxies)?.trim() ?: request.local.remoteAddress)
}

// A single IPv6 customer has at least a /64 of addresses to guess from
internal fun networkOf(address: String): String {
    val parsed = runCatching { InetAddress.ofLiteral(address) }.getOrNull() as? Inet6Address ?: return address
    return InetAddress.getByAddress(parsed.address.copyOf(8).copyOf(16)).hostAddress
}
