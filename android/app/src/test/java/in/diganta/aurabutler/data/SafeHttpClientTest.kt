package `in`.diganta.aurabutler.data

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class SafeHttpClientTest {
    @Test
    fun readUtf8RejectsBodiesLargerThanTheConfiguredLimit() {
        val stream = ByteArrayInputStream("123456".toByteArray())
        val error = runCatching { SafeHttpClient.readUtf8(stream, maxBytes = 5) }
            .exceptionOrNull()

        assertTrue(error is IOException)
    }

    @Test
    fun readUtf8RejectsAnInvalidLimit() {
        val error = runCatching {
            SafeHttpClient.readUtf8(ByteArrayInputStream(byteArrayOf(1)), maxBytes = 0)
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun readUtf8AllowsExplicitMediaResponsesAboveTheNormalJsonCap() {
        val mediaBytes = ByteArray(9 * 1024 * 1024) { 'x'.code.toByte() }
        val decoded = SafeHttpClient.readUtf8(
            ByteArrayInputStream(mediaBytes),
            maxBytes = SafeHttpClient.MAX_ALLOWED_MEDIA_RESPONSE_BYTES
        )
        assertEquals(mediaBytes.size, decoded.length)
        assertEquals(8 * 1024 * 1024, SafeHttpClient.MAX_ALLOWED_RESPONSE_BYTES)
    }

    @Test
    fun mediaResponseCapRemainsFinite() {
        assertEquals(32 * 1024 * 1024, SafeHttpClient.MAX_ALLOWED_MEDIA_RESPONSE_BYTES)
    }

    @Test
    fun postRejectsNonPositiveTimeoutBeforeOpeningConnection() {
        val error = runCatching {
            SafeHttpClient.postJson(
                endpoint = "https://example.com/v1",
                body = "{}",
                userAgent = "AURA-test",
                connectTimeoutMs = 0,
                readTimeoutMs = 1_000
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun postRejectsCredentialsEmbeddedInEndpointUrl() {
        val error = runCatching {
            SafeHttpClient.postJson(
                endpoint = "https://user:password@example.com/v1",
                body = "{}",
                userAgent = "AURA-test",
                connectTimeoutMs = 1_000,
                readTimeoutMs = 1_000
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun postRejectsRequestsOverTheBodyLimitBeforeOpeningConnection() {
        val oversizedBody = "x".repeat(SafeHttpClient.MAX_ALLOWED_REQUEST_BYTES + 1)
        val error = runCatching {
            SafeHttpClient.postJson(
                endpoint = "https://example.com/v1",
                body = oversizedBody,
                userAgent = "AURA-test",
                connectTimeoutMs = 1_000,
                readTimeoutMs = 1_000
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun requestBodyLimitIsSixteenMiB() {
        assertEquals(16 * 1024 * 1024, SafeHttpClient.MAX_ALLOWED_REQUEST_BYTES)
    }

    @Test
    fun postFollowsLocalHttp302Redirect() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val serverThread = thread(isDaemon = true) {
                runCatching {
                    server.accept().use { socket ->
                        socket.getInputStream().bufferedReader().use { reader ->
                            reader.readLine()
                            while (reader.readLine().isNotEmpty()) Unit
                        }
                        socket.getOutputStream().write(
                            ("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:${server.localPort}/final\r\n" +
                                "Content-Length: 0\r\n\r\n").toByteArray(StandardCharsets.UTF_8)
                        )
                        socket.getOutputStream().flush()
                    }
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        reader.readLine()
                        while (reader.readLine().isNotEmpty()) Unit
                        socket.getOutputStream().write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}")
                                .toByteArray(StandardCharsets.UTF_8)
                        )
                        socket.getOutputStream().flush()
                    }
                }
            }

            val response = SafeHttpClient.postJson(
                endpoint = "http://127.0.0.1:${server.localPort}/start",
                body = "{}",
                userAgent = "AURA-test",
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000
            )

            assertEquals(200, response.status)
            assertEquals("{}", response.body)
            serverThread.join(2_000)
        }
    }
}
