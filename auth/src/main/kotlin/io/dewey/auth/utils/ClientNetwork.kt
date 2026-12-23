package io.dewey.auth.utils

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Where this call comes from. Every proxy appends the address it was called from to X-Forwarded-For, so with
 * [trustedProxies] of them only that many entries at the end are true. The client can make up all before those.
 */
internal fun ApplicationCall.clientNetwork(trustedProxies: Int): String {
    val forwarded =
        request.headers
            .getAll(HttpHeaders.XForwardedFor)
            .orEmpty()
            .flatMap { it.split(',') }
    return networkOf(forwarded.getOrNull(forwarded.size - trustedProxies)?.trim() ?: request.local.remoteAddress)
}

/** The [address], or for IPv6 its /64, because a single customer has at least that many addresses to choose from. */
internal fun networkOf(address: String): String {
    val parsed = runCatching { InetAddress.ofLiteral(address) }.getOrNull() as? Inet6Address ?: return address
    return InetAddress.getByAddress(parsed.address.copyOf(8).copyOf(16)).hostAddress
}
