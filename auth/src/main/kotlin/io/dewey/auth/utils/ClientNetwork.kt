package io.dewey.auth.utils

import io.github.oshai.kotlinlogging.KotlinLogging.logger
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

private val log = logger {}
private val warnedAboutProxy = AtomicBoolean()

// Each proxy appends the address that called it, so the client can make up all but the last [trustedProxies] entries
internal fun ApplicationCall.clientNetwork(trustedProxies: Int): String {
    val forwarded =
        request.headers
            .getAll(HttpHeaders.XForwardedFor)
            .orEmpty()
            .flatMap { it.split(',') }
    if (trustedProxies == 0 && forwarded.isNotEmpty() && !warnedAboutProxy.getAndSet(true)) {
        log.warn {
            "A login came through a reverse proxy, but DEWEY_TRUSTED_PROXIES is not set. All clients share one limit " +
                "for wrong passwords, so anyone can lock a user out. Set it to the number of proxies in front of the server."
        }
    }
    return networkOf(forwarded.getOrNull(forwarded.size - trustedProxies)?.trim() ?: request.local.remoteAddress)
}

// A single IPv6 customer has at least a /64 of addresses to guess from
internal fun networkOf(address: String): String {
    val host = withoutPort(address)
    val parsed = runCatching { InetAddress.ofLiteral(host) }.getOrNull() as? Inet6Address ?: return host
    return InetAddress.getByAddress(parsed.address.copyOf(8).copyOf(16)).hostAddress
}

// Some proxies append the port of the connection too, which changes with every new one
private fun withoutPort(address: String): String =
    when {
        address.startsWith('[') -> address.substring(1).substringBefore(']')
        address.count { it == ':' } == 1 -> address.substringBefore(':')
        else -> address
    }
