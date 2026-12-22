package io.dewey.server.common

import java.net.InetAddress

// From the special purpose address registries of the IANA
private val RESERVED_V4 =
    listOf(
        "0.0.0.0/8",
        "10.0.0.0/8",
        "100.64.0.0/10",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.0.0.0/24",
        "192.0.2.0/24",
        "192.168.0.0/16",
        "198.18.0.0/15",
        "198.51.100.0/24",
        "203.0.113.0/24",
        "224.0.0.0/3",
    ).map(::AddressRange)

private val PUBLIC_V6 = AddressRange("2000::/3")

private val RESERVED_V6 = listOf("2001::/23", "2001:db8::/32", "2002::/16").map(::AddressRange)

// A network without IPv4 reaches the rest of the internet through these, which end in the IPv4 address they stand for
private val NAT64 = AddressRange("64:ff9b::/96")

/** Whether anyone on the internet could reach this address, so that the server gives nothing away by connecting to it. */
fun InetAddress.isPublic(): Boolean =
    when {
        address.size == 4 -> RESERVED_V4.none { this in it }
        this in NAT64 -> InetAddress.getByAddress(address.copyOfRange(12, 16)).isPublic()
        else -> this in PUBLIC_V6 && RESERVED_V6.none { this in it }
    }

private class AddressRange(
    cidr: String,
) {
    private val base = InetAddress.getByName(cidr.substringBefore('/')).address
    private val prefixLength = cidr.substringAfter('/').toInt()

    operator fun contains(other: InetAddress): Boolean {
        val bytes = other.address
        return bytes.size == base.size &&
            (0..<prefixLength).all { bit ->
                val mask = 0x80 shr (bit % 8)
                bytes[bit / 8].toInt() and mask == base[bit / 8].toInt() and mask
            }
    }
}
