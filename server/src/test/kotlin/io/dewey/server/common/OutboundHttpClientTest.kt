package io.dewey.server.common

import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.InetAddress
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

    @Test
    fun `a private address is refused, also after a redirect`() {
        val addresses = mapOf("public.example" to "8.8.8.8", "private.example" to "10.0.0.1")
        val dns = PublicDns { host -> listOf(InetAddress.getByName(addresses.getValue(host))) }
        val reached = mutableListOf<String>()
        val client =
            outboundHttpClient(dns) {
                engine {
                    addInterceptor { chain ->
                        reached += chain.request().url.host
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "http://private.example/")
                            .body("".toResponseBody())
                            .build()
                    }
                }
            }

        client.use {
            runBlocking {
                assertFailsWith<UnknownHostException> { it.get("http://private.example/") }
                assertFailsWith<UnknownHostException> { it.get("http://public.example/") }
            }
        }
        assertEquals(listOf("public.example"), reached)
    }
}
