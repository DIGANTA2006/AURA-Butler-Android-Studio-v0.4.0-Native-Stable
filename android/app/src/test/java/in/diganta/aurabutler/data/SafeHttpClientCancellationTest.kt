package `in`.diganta.aurabutler.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class SafeHttpClientCancellationTest {

    @Test
    fun executeCancellableAbortsStalledSocketPromptly() = runBlocking {
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            val streamingStarted = CountDownLatch(1)
            val serverThread = thread(isDaemon = true) {
                runCatching {
                    server.accept().use { socket ->
                        socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 65536\r\n\r\n"
                                .toByteArray(StandardCharsets.UTF_8)
                        )
                        socket.getOutputStream().flush()
                        streamingStarted.countDown()
                        Thread.sleep(15_000)
                    }
                }
            }

            val sawCancellation = AtomicBoolean(false)
            val startMs = System.currentTimeMillis()
            val job = launch(Dispatchers.IO) {
                val connection = SafeHttpClient.open(
                    "http://127.0.0.1:${server.localPort}/stalled",
                    allowLoopbackHttp = true
                ).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                try {
                    SafeHttpClient.executeCancellable(connection) { conn ->
                        SafeHttpClient.readUtf8(conn.inputStream)
                    }
                } catch (e: CancellationException) {
                    sawCancellation.set(true)
                    throw e
                }
            }

            assertTrue("Server should accept the loopback connection", streamingStarted.await(5, TimeUnit.SECONDS))
            delay(150)
            job.cancel()
            job.join()
            serverThread.interrupt()

            val elapsedMs = System.currentTimeMillis() - startMs
            assertTrue("Expected CancellationException on aborted socket", sawCancellation.get())
            assertTrue("Socket should abort well before 10s readTimeout (took ${elapsedMs}ms)", elapsedMs < 4_000)
        }
    }

    @Test
    fun readUtf8HonorsThreadInterruption() {
        Thread.currentThread().interrupt()
        try {
            val error = runCatching {
                SafeHttpClient.readUtf8(ByteArrayInputStream("hello".toByteArray()))
            }.exceptionOrNull()
            assertTrue("Expected InterruptedIOException when thread is interrupted", error is InterruptedIOException)
        } finally {
            Thread.interrupted()
        }
    }
}
