package `in`.diganta.aurabutler.runtime

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Validates and sanitizes HTTP endpoints for AURA cloud communication.
 * Enforces HTTPS, host allow-lists, port restrictions, redirect safety,
 * and anti-rollback configuration verification.
 */
class SafeEndpointValidator(
    private val manifestVerificationKeyB64: String,
    private val allowedRedirectHosts: Set<String> = setOf(
        "api.groq.com",
        "integrate.api.nvidia.com",
        "ai.api.nvidia.com",
        "climate.api.nvidia.com",
        "generativelanguage.googleapis.com",
        "api.openai.com",
        "gnews.io",
        // Exact AURA-owned Modal deployments listed in endpoint-manifest.json.
        "diganta2006--aura-dual-model-server-qwentext-web.modal.run",
        "diganta2006--aura-dual-model-server-gemmavision-web.modal.run",
        "diganta2006--aura-dual-model-server-researchgateway-web.modal.run"
    ),
    private val allowedRedirectPorts: Set<Int> = setOf(443),
    private val requireHttps: Boolean = true,
    private val maxRedirects: Int = 5
) {
    private val gson = Gson()
    private val manifestVerificationKey: PublicKey = loadVerificationKey()

    private fun loadVerificationKey(): PublicKey {
        val keyBytes = Base64.decode(manifestVerificationKeyB64, Base64.NO_WRAP)
        val spec = X509EncodedKeySpec(keyBytes)
        val factory = KeyFactory.getInstance("EC")
        return factory.generatePublic(spec)
    }

    @Throws(EndpointValidationException::class)
    fun validateEndpoint(endpoint: String, isLocal: Boolean = false): String {
        val uri = try {
            URI.create(endpoint.trim())
        } catch (e: Exception) {
            throw EndpointValidationException("Invalid URI syntax: ${e.message}")
        }

        if (uri.userInfo != null) {
            throw EndpointValidationException("Embedded credentials not allowed in endpoint")
        }

        if (uri.fragment != null) {
            throw EndpointValidationException("URL fragments not allowed in endpoint")
        }

        val scheme = uri.scheme?.lowercase() ?: throw EndpointValidationException("Missing scheme")
        if (scheme != "https" && scheme != "http") {
            throw EndpointValidationException("Only HTTP or HTTPS endpoints are supported")
        }

        val host = uri.host?.lowercase() ?: throw EndpointValidationException("Missing host")
        val privateEndpoint = LocalEndpointClassifier.isLocalEndpoint(uri.toString())
        if (isLocal && !privateEndpoint) {
            throw EndpointValidationException("The configured local endpoint is not a loopback, private-network, or local DNS address.")
        }
        if (privateEndpoint) {
            // A private endpoint may use HTTP or HTTPS and a user-selected local port.
        } else {
            if (requireHttps && scheme != "https") {
                throw EndpointValidationException("HTTPS required for cloud endpoints")
            }
            if (!isAllowedCloudHost(host)) {
                throw EndpointValidationException("Host not in allowed cloud hosts: $host")
            }
        }

        val port = uri.port
        if (port != -1) {
            if (privateEndpoint) {
                if (port !in 1..65535) {
                    throw EndpointValidationException("Local port out of range: $port")
                }
            } else if (port !in allowedRedirectPorts) {
                throw EndpointValidationException("Port not allowed: $port")
            }
        }

        return uri.toString()
    }

    private fun isAllowedCloudHost(host: String): Boolean {
        return allowedRedirectHosts.contains(host)
    }

    @Throws(RedirectValidationException::class)
    fun validateRedirect(
        originalUrl: String,
        redirectUrl: String,
        originalAuthToken: String?
    ): Pair<String, String?> {
        val originalUri = URI.create(originalUrl)
        val redirectUri = try {
            URI.create(redirectUrl)
        } catch (e: Exception) {
            throw RedirectValidationException("Invalid redirect URI: ${e.message}")
        }

        val resolvedRedirect = if (redirectUri.isAbsolute) {
            redirectUri
        } else {
            originalUri.resolve(redirectUri)
        }

        val cleanedRedirect = if (resolvedRedirect.fragment != null) {
            val scheme = resolvedRedirect.scheme
            val authority = resolvedRedirect.authority
            val path = resolvedRedirect.path
            val query = resolvedRedirect.query
            URI.create("$scheme://$authority$path${query?.let { "?$it" } ?: ""}")
        } else {
            resolvedRedirect
        }

        val scheme = cleanedRedirect.scheme?.lowercase() ?: throw RedirectValidationException("Missing scheme in redirect")
        if (requireHttps && scheme != "https") {
            throw RedirectValidationException("HTTPS required for redirects")
        }

        val host = cleanedRedirect.host?.lowercase() ?: throw RedirectValidationException("Missing host in redirect")
        if (!allowedRedirectHosts.contains(host)) {
            throw RedirectValidationException("Redirect host not allowed: $host")
        }

        val port = cleanedRedirect.port
        if (port != -1 && port !in allowedRedirectPorts) {
            throw RedirectValidationException("Redirect port not allowed: $port")
        }

        if (cleanedRedirect.userInfo != null) {
            throw RedirectValidationException("Embedded credentials not allowed in redirect")
        }

        val hostChanged = !host.equals(originalUri.host?.lowercase(), ignoreCase = true)
        val authTokenForRedirect = if (hostChanged) null else originalAuthToken

        return Pair(cleanedRedirect.toString(), authTokenForRedirect)
    }

    @Throws(ConfigVerificationException::class)
    fun verifyManifest(manifestJson: String, signatureB64: String): JsonObject {
        val manifestBytes = manifestJson.toByteArray(StandardCharsets.UTF_8)
        val signatureBytes = Base64.decode(signatureB64, Base64.NO_WRAP)

        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(manifestVerificationKey)
        sig.update(manifestBytes)
        if (!sig.verify(signatureBytes)) {
            throw ConfigVerificationException("Manifest signature verification failed")
        }

        val manifest = JsonParser.parseString(manifestJson).asJsonObject

        val requiredFields = listOf("version", "textEndpoint", "visionEndpoint", "researchEndpoint", "models", "budgets", "timestamp", "nonce")
        for (field in requiredFields) {
            if (!manifest.has(field)) {
                throw ConfigVerificationException("Manifest missing required field: $field")
            }
        }

        return manifest
    }

    fun computeHmac(secret: String, payload: ByteArray): String {
        val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(keySpec)
        val hmacBytes = mac.doFinal(payload)
        return Base64.encodeToString(hmacBytes, Base64.NO_WRAP)
    }

    fun computeSha256(content: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(content)
        return hash.joinToString("") { "%02x".format(it) }
    }

    @Throws(EndpointValidationException::class)
    fun validateRequestSize(body: ByteArray, maxBytes: Long = 16 * 1024 * 1024) {
        if (body.size.toLong() > maxBytes) {
            throw EndpointValidationException("Request body exceeds maximum size: ${body.size} > $maxBytes")
        }
    }

    @Throws(EndpointValidationException::class)
    fun validateResponseSize(body: ByteArray, maxBytes: Long = 8 * 1024 * 1024) {
        if (body.size.toLong() > maxBytes) {
            throw EndpointValidationException("Response body exceeds maximum size: ${body.size} > $maxBytes")
        }
    }

    companion object {
        const val DEFAULT_MAX_REQUEST_BYTES = 16 * 1024 * 1024L
        const val DEFAULT_MAX_RESPONSE_BYTES = 8 * 1024 * 1024L

        fun isLoopback(host: String?): Boolean {
            return host?.lowercase()?.let {
                it == "127.0.0.1" || it == "localhost" || it == "::1" || it == "[::1]" || it.startsWith("127.")
            } ?: false
        }

        @Throws(EndpointValidationException::class)
        fun normalizeOpenAiEndpoint(endpoint: String): String {
            return normalizeOpenAiEndpoint(endpoint, LocalEndpointClassifier.isLocalEndpoint(endpoint))
        }

        @Throws(EndpointValidationException::class)
        fun normalizeOpenAiEndpoint(endpoint: String, isLocal: Boolean): String {
            val validated = validateEndpointStatic(endpoint, isLocal)
            val uri = URI.create(validated)
            val rawPath = (uri.path ?: "").trimEnd('/')
            val normalizedPath = when {
                rawPath.endsWith("/v1/chat/completions") -> rawPath
                rawPath.endsWith("/v1") -> "$rawPath/chat/completions"
                rawPath.isEmpty() -> "/v1/chat/completions"
                else -> "$rawPath/v1/chat/completions"
            }
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val queryPart = uri.query?.let { "?$it" } ?: ""
            return URI.create("${uri.scheme}://${uri.host}$portPart$normalizedPath$queryPart").toString()
        }

        @Throws(EndpointValidationException::class)
        fun normalizeOrDefault(endpoint: String?, defaultEndpoint: String): String {
            val candidate = if (endpoint.isNullOrBlank()) defaultEndpoint else endpoint
            return normalizeOrDefault(endpoint, defaultEndpoint, LocalEndpointClassifier.isLocalEndpoint(candidate))
        }

        @Throws(EndpointValidationException::class)
        fun normalizeOrDefault(endpoint: String?, defaultEndpoint: String, isLocal: Boolean): String {
            return if (endpoint.isNullOrBlank()) {
                validateEndpointStatic(defaultEndpoint, isLocal)
            } else {
                validateEndpointStatic(endpoint, isLocal)
            }
        }

        @Throws(EndpointValidationException::class)
        private fun validateEndpointStatic(endpoint: String, isLocal: Boolean): String {
            val uri = try {
                URI.create(endpoint.trim())
            } catch (e: Exception) {
                throw EndpointValidationException("Invalid URI syntax: ${e.message}")
            }

            if (uri.userInfo != null) {
                throw EndpointValidationException("Embedded credentials not allowed in endpoint")
            }

            if (uri.fragment != null) {
                throw EndpointValidationException("URL fragments not allowed in endpoint")
            }

            val scheme = uri.scheme?.lowercase() ?: throw EndpointValidationException("Missing scheme")
            if (scheme != "https" && !isLocal) {
                throw EndpointValidationException("HTTPS required for cloud endpoints")
            }
            if (isLocal && scheme != "http" && scheme != "https") {
                throw EndpointValidationException("Local endpoints must use HTTP or HTTPS")
            }

            val host = uri.host?.lowercase() ?: throw EndpointValidationException("Missing host")
            val privateEndpoint = LocalEndpointClassifier.isLocalEndpoint(uri.toString())
            if (isLocal && !privateEndpoint) {
                throw EndpointValidationException("The configured local endpoint is not a loopback, private-network, or local DNS address.")
            }
            if (privateEndpoint) {
                // Private LAN model servers (RFC1918, IPv6 ULA/link-local, mDNS and loopback)
                // are valid user-selected local endpoints. They must never be mistaken for cloud.
            } else if (!isAllowedCloudHostStatic(host)) {
                throw EndpointValidationException("Host not in allowed cloud hosts: $host")
            }

            val port = uri.port
            if (port != -1) {
                if (privateEndpoint) {
                    if (port !in 1..65535) {
                        throw EndpointValidationException("Local port out of range: $port")
                    }
                } else if (port != 443) {
                    throw EndpointValidationException("Port not allowed: $port")
                }
            }

            return uri.toString()
        }

        private fun isAllowedCloudHostStatic(host: String): Boolean {
            return host == "api.groq.com" || host == "integrate.api.nvidia.com" || host == "ai.api.nvidia.com" || host == "climate.api.nvidia.com" || host == "generativelanguage.googleapis.com" || host == "api.openai.com" || host == "gnews.io" ||
                host == "diganta2006--aura-dual-model-server-qwentext-web.modal.run" ||
                host == "diganta2006--aura-dual-model-server-gemmavision-web.modal.run" ||
                host == "diganta2006--aura-dual-model-server-researchgateway-web.modal.run"
        }
    }
}

class EndpointValidationException(message: String) : IllegalArgumentException(message)
class RedirectValidationException(message: String) : IllegalArgumentException(message)
class ConfigVerificationException(message: String) : Exception(message)