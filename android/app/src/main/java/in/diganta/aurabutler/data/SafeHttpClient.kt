package `in`.diganta.aurabutler.data

import `in`.diganta.aurabutler.runtime.SafeEndpointValidator
import `in`.diganta.aurabutler.runtime.LocalEndpointClassifier
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Small hardened HTTP boundary with bounded response bodies, cancellation hooks, and trusted redirect support. */
object SafeHttpClient {
    data class TextResponse(
        val status: Int,
        val body: String,
        val finalUrl: String
    )

    private val ioExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "aura-http-io").apply { isDaemon = true }
    }

    fun open(
        endpoint: String,
        allowLocalHttp: Boolean = true
    ): HttpURLConnection {
        val uri = runCatching { URI(endpoint.trim()) }.getOrElse {
            throw IllegalArgumentException("AURA blocked an invalid network endpoint.")
        }
        val url = URL(endpoint)
        val protocol = url.protocol.lowercase()
        val localAddress = LocalEndpointClassifier.isLocalEndpoint(uri.toString())
        require(protocol == "https" || (protocol == "http" && allowLocalHttp && localAddress)) {
            "AURA blocks unencrypted HTTP except to an explicitly configured private/local inference endpoint."
        }
        require(uri.userInfo.isNullOrBlank() && uri.fragment == null) {
            "AURA blocked credentials or fragments embedded in the network endpoint."
        }
        return (url.openConnection() as HttpURLConnection).apply {
            useCaches = false
            instanceFollowRedirects = false
        }
    }

    suspend fun <T> executeCancellable(
        connection: HttpURLConnection,
        block: (HttpURLConnection) -> T
    ): T {
        currentCoroutineContext().ensureActive()
        return suspendCancellableCoroutine { cont ->
            val cancelled = AtomicBoolean(false)
            val active = AtomicReference<HttpURLConnection?>(connection)
            val workerThread = AtomicReference<Thread?>(null)
            val futureRef = AtomicReference<Future<*>?>(null)

            cont.invokeOnCancellation {
                cancelled.set(true)
                workerThread.get()?.interrupt()
                futureRef.get()?.cancel(true)
                val connToClose = active.getAndSet(null)
                if (connToClose != null) {
                    ioExecutor.execute { runCatching { connToClose.disconnect() } }
                }
            }

            val future = ioExecutor.submit {
                workerThread.set(Thread.currentThread())
                try {
                    if (cancelled.get()) return@submit
                    val result = block(connection)
                    if (!cancelled.get() && cont.isActive) {
                        cont.resume(result)
                    }
                } catch (t: Throwable) {
                    if (!cancelled.get() && cont.isActive) {
                        cont.resumeWithException(t)
                    }
                } finally {
                    workerThread.set(null)
                    runCatching { active.getAndSet(null)?.disconnect() }
                    Thread.interrupted()
                }
            }
            futureRef.set(future)
            if (cancelled.get()) {
                future.cancel(true)
            }
        }
    }

    suspend fun postJsonCancellable(
        endpoint: String,
        body: String,
        bearerToken: String = "",
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
        extraHeaders: Map<String, String> = emptyMap()
    ): TextResponse = postJsonFollowingTrustedRedirectsCancellable(
        endpoint = endpoint,
        body = body,
        bearerToken = bearerToken,
        userAgent = userAgent,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        maxResponseBytes = maxResponseBytes,
        maxRedirects = 10,
        extraHeaders = extraHeaders
    )

    suspend fun postJsonFollowingTrustedRedirectsCancellable(
        endpoint: String,
        body: String,
        bearerToken: String = "",
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
        maxRedirects: Int = 10,
        extraHeaders: Map<String, String> = emptyMap()
    ): TextResponse {
        currentCoroutineContext().ensureActive()
        return suspendCancellableCoroutine { cont ->
            val cancelled = AtomicBoolean(false)
            val activeConnection = AtomicReference<HttpURLConnection?>(null)
            val workerThread = AtomicReference<Thread?>(null)
            val futureRef = AtomicReference<Future<*>?>(null)

            cont.invokeOnCancellation {
                cancelled.set(true)
                workerThread.get()?.interrupt()
                futureRef.get()?.cancel(true)
                val connToClose = activeConnection.getAndSet(null)
                if (connToClose != null) {
                    ioExecutor.execute { runCatching { connToClose.disconnect() } }
                }
            }

            val future = ioExecutor.submit {
                workerThread.set(Thread.currentThread())
                try {
                    if (cancelled.get()) return@submit
                    val response = postJsonFollowingTrustedRedirectsInternal(
                        endpoint = endpoint,
                        body = body,
                        bearerToken = bearerToken,
                        userAgent = userAgent,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        maxResponseBytes = maxResponseBytes,
                        maxRedirects = maxRedirects,
                        extraHeaders = extraHeaders,
                        activeConnection = activeConnection,
                        isCancelled = { cancelled.get() || Thread.currentThread().isInterrupted }
                    )
                    if (!cancelled.get() && cont.isActive) {
                        cont.resume(response)
                    }
                } catch (t: Throwable) {
                    if (!cancelled.get() && cont.isActive) {
                        cont.resumeWithException(t)
                    }
                } finally {
                    workerThread.set(null)
                    runCatching { activeConnection.getAndSet(null)?.disconnect() }
                    Thread.interrupted()
                }
            }
            futureRef.set(future)
            if (cancelled.get()) {
                future.cancel(true)
            }
        }
    }

    fun postJson(
        endpoint: String,
        body: String,
        bearerToken: String = "",
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
        extraHeaders: Map<String, String> = emptyMap()
    ): TextResponse = postJsonFollowingTrustedRedirects(
        endpoint = endpoint,
        body = body,
        bearerToken = bearerToken,
        userAgent = userAgent,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        maxResponseBytes = maxResponseBytes,
        maxRedirects = 10,
        extraHeaders = extraHeaders
    )

    fun postJsonFollowingTrustedRedirects(
        endpoint: String,
        body: String,
        bearerToken: String = "",
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
        maxRedirects: Int = 10,
        extraHeaders: Map<String, String> = emptyMap()
    ): TextResponse = postJsonFollowingTrustedRedirectsInternal(
        endpoint = endpoint,
        body = body,
        bearerToken = bearerToken,
        userAgent = userAgent,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs,
        maxResponseBytes = maxResponseBytes,
        maxRedirects = maxRedirects,
        extraHeaders = extraHeaders,
        activeConnection = null,
        isCancelled = { Thread.currentThread().isInterrupted }
    )

    private fun postJsonFollowingTrustedRedirectsInternal(
        endpoint: String,
        body: String,
        bearerToken: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        maxResponseBytes: Int,
        maxRedirects: Int,
        extraHeaders: Map<String, String>,
        activeConnection: AtomicReference<HttpURLConnection?>?,
        isCancelled: () -> Boolean
    ): TextResponse {
        require(maxRedirects in 0..20)
        require(connectTimeoutMs in 1..MAX_TIMEOUT_MS) {
            "AURA requires a positive, bounded HTTP connect timeout."
        }
        require(readTimeoutMs in 1..MAX_TIMEOUT_MS) {
            "AURA requires a positive, bounded HTTP read timeout."
        }
        require(maxResponseBytes in 1..MAX_ALLOWED_MEDIA_RESPONSE_BYTES) {
            "AURA requires a bounded HTTP response size."
        }

        val original = URI(endpoint)
        val scheme = original.scheme?.lowercase().orEmpty()
        val originalHost = original.host?.lowercase().orEmpty()
        val originalIsPrivate = LocalEndpointClassifier.isLocalEndpoint(original.toString())
        val originalIsLocalHttp = scheme == "http" && originalIsPrivate
        require(scheme == "https" || originalIsLocalHttp) {
            "AURA blocks unencrypted cloud endpoints; HTTP is allowed only for private/local inference servers."
        }
        require(originalHost.isNotBlank()) { "The endpoint does not include a valid host." }
        require(original.userInfo.isNullOrBlank() && original.fragment == null) {
            "AURA blocked credentials or fragments embedded in the endpoint URL."
        }
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        require(bodyBytes.size <= MAX_ALLOWED_REQUEST_BYTES) {
            "The request body exceeded AURA's safety limit."
        }
        val originalIsModal = false

        var current = endpoint
        var method = "POST"
        var redirects = 0

        while (true) {
            if (isCancelled()) {
                throw InterruptedIOException("The HTTP request was cancelled.")
            }
            val currentHost = URI(current).host?.lowercase().orEmpty()
            val connection = open(current, allowLocalHttp = originalIsLocalHttp).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = method == "POST"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", userAgent)
                if (currentHost == originalHost) {
                    bearerToken.trim().takeIf(String::isNotBlank)?.let {
                        setRequestProperty("Authorization", "Bearer $it")
                    }
                }
                extraHeaders.forEach { (name, value) ->
                    setRequestProperty(name, value)
                }
                if (method == "POST") {
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            activeConnection?.set(connection)

            try {
                if (isCancelled()) {
                    throw InterruptedIOException("The HTTP request was cancelled.")
                }
                if (method == "POST") {
                    connection.outputStream.use { output ->
                        output.write(bodyBytes)
                    }
                }

                val status = connection.responseCode
                if (status in setOf(
                        HttpURLConnection.HTTP_MOVED_PERM,
                        HttpURLConnection.HTTP_MOVED_TEMP,
                        HttpURLConnection.HTTP_SEE_OTHER,
                        307,
                        308
                    )) {
                    val location = connection.getHeaderField("Location")
                        ?.trim()
                        ?.takeIf(String::isNotBlank)
                        ?: throw IOException("Redirect had no location.")
                    val next = URI(current).resolve(location)
                    val nextHost = next.host?.lowercase().orEmpty()
                    val nextScheme = next.scheme?.lowercase().orEmpty()
                    val nextIsPrivate = LocalEndpointClassifier.isLocalEndpoint(next.toString())
                    val nextIsLocalHttp = nextScheme == "http" && nextIsPrivate

                    // Allow redirects for local/private endpoints that stay on the same private host
                    // and use HTTP (no scheme downgrade from HTTPS to HTTP)
                    val samePrivateHost = originalIsLocalHttp && nextIsPrivate && nextHost == originalHost
                    val schemeSafe = !(scheme == "https" && nextScheme == "http")

                    if (originalIsLocalHttp && !samePrivateHost) {
                        throw IOException("AURA does not follow redirects from a private HTTP inference endpoint to a different host.")
                    }
                    if (redirects >= maxRedirects) {
                        throw IOException("The result redirected too many times.")
                    }
                    if (!schemeSafe) {
                        throw IOException("AURA blocked a redirect that downgrades from HTTPS to HTTP.")
                    }
                    validateTrustedRedirect(
                        originalHost = originalHost,
                        originalIsModal = originalIsModal,
                        originalIsLocalHttp = originalIsLocalHttp,
                        target = next
                    )
                    current = next.toString()
                    method = if (status in setOf(307, 308)) method else "GET"
                    redirects += 1
                    continue
                }

                val responseBody = readUtf8(
                    if (status in 200..299) connection.inputStream else connection.errorStream,
                    maxResponseBytes,
                    isCancelled
                )
                return TextResponse(status, responseBody, current)
            } finally {
                activeConnection?.compareAndSet(connection, null)
                runCatching { connection.disconnect() }
            }
        }
    }

    private fun validateTrustedRedirect(
        originalHost: String,
        originalIsModal: Boolean,
        originalIsLocalHttp: Boolean,
        target: URI
    ) {
        val scheme = target.scheme?.lowercase().orEmpty()
        val host = target.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "AURA blocked a redirect without a host." }
        require(target.userInfo.isNullOrBlank()) { "AURA blocked credentials in a redirect URL." }
        require(host == originalHost) { "AURA blocked an unexpected cross-domain redirect." }
        if (originalIsLocalHttp) {
            require(scheme == "http") { "AURA blocked a private HTTP redirect that changed scheme." }
            return
        }
        require(scheme == "https") { "AURA blocked an unencrypted cloud redirect." }
        require(target.port == -1 || target.port == 443) {
            "AURA blocked a redirect to a non-standard HTTPS port."
        }
    }

    fun readUtf8(
        stream: InputStream?,
        maxBytes: Int = DEFAULT_MAX_RESPONSE_BYTES
    ): String = readUtf8(stream, maxBytes) { Thread.currentThread().isInterrupted }

    private fun readUtf8(
        stream: InputStream?,
        maxBytes: Int,
        isCancelled: () -> Boolean
    ): String {
        if (stream == null) return ""
        require(maxBytes in 1..MAX_ALLOWED_MEDIA_RESPONSE_BYTES)
        stream.use { input ->
            val output = ByteArrayOutputStream(minOf(maxBytes, 32 * 1024))
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                if (isCancelled()) {
                    throw InterruptedIOException("HTTP response read was cancelled.")
                }
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > maxBytes) {
                    throw IOException("The remote response exceeded AURA's safety limit.")
                }
                output.write(buffer, 0, count)
            }
            return output.toString(StandardCharsets.UTF_8.name())
        }
    }

    const val DEFAULT_MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    const val MAX_ALLOWED_RESPONSE_BYTES = 8 * 1024 * 1024
    // Video APIs return base64-encoded MP4 inside JSON. Keep the larger cap scoped
    // to callers that explicitly opt into media-sized responses.
    const val MAX_ALLOWED_MEDIA_RESPONSE_BYTES = 32 * 1024 * 1024
    const val MAX_ALLOWED_REQUEST_BYTES = 16 * 1024 * 1024
    private const val MAX_TIMEOUT_MS = 5 * 60 * 1_000
}