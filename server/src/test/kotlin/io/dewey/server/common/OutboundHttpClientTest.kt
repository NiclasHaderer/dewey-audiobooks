package io.dewey.server.common

import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OutboundHttpClientTest {
    @Test
    fun `an IPv6 address that a NAT64 gateway connects to a private IPv4 address is refused`() {
        // 169.254.169.254, 10.0.0.1 and 127.0.0.1
        for (address in listOf("64:ff9b::a9fe:a9fe", "64:ff9b::a00:1", "64:ff9b::7f00:1")) {
            assertFailsWith<UnknownHostException>(address) { PublicDns().lookup(address) }
        }
        // 8.8.8.8
        assertEquals(1, PublicDns().lookup("64:ff9b::808:808").size)
    }
}
