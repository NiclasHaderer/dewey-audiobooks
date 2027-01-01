package io.dewey.app

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

// Answers every request with a status line, which can have more headers after it, and a body.
class TestServer(
    private val answer: (head: List<String>) -> Pair<String, ByteArray>,
) : Closeable {
    private val socket = ServerSocket(0, 0, InetAddress.getLoopbackAddress())

    val origin = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    socket.accept().use { connection ->
                        val head =
                            connection.getInputStream().bufferedReader().let { reader ->
                                generateSequence(reader::readLine).takeWhile { it.isNotEmpty() }.toList()
                            }
                        val (status, body) = answer(head)
                        connection.getOutputStream().apply {
                            write(
                                "HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(),
                            )
                            write(body)
                        }
                    }
                }
            }
        }
    }

    override fun close() = socket.close()
}

fun List<String>.login() = firstOrNull { it.startsWith("Authorization: ") }?.substringAfter(": ")
