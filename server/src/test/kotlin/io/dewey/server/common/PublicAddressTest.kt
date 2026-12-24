package io.dewey.server.common

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals

class PublicAddressTest {
    private fun publicOnesOf(vararg addresses: String) = addresses.filter { InetAddress.getByName(it).isPublic() }

    @Test
    fun `addresses anyone can reach are public`() {
        val addresses = arrayOf("8.8.8.8", "100.128.0.1", "172.32.0.1", "2606:4700::1111", "64:ff9b::808:808")

        assertEquals(addresses.toList(), publicOnesOf(*addresses))
    }

    @Test
    fun `reserved addresses are not`() {
        val reserved =
            publicOnesOf(
                "0.0.0.0",
                "10.0.0.1",
                "100.64.0.1",
                "127.0.0.1",
                "169.254.169.254",
                "172.31.255.255",
                "192.0.0.1",
                "192.168.1.1",
                "198.19.0.1",
                "224.0.0.1",
                "255.255.255.255",
                "::",
                "::1",
                "::127.0.0.1",
                "::ffff:127.0.0.1",
                "::ffff:0:127.0.0.1",
                "fe80::1",
                "fd00::1",
                "fec0::1",
                "ff02::1",
                "2002:7f00:1::",
                "2001:0:1::1",
                "64:ff9b::a9fe:a9fe",
                "64:ff9b:1::1",
            )

        assertEquals(emptyList(), reserved)
    }
}
