package `in`.diganta.aurabutler.runtime

import java.net.InetAddress
import java.net.URI
import java.util.Locale

/** Classifies private/local inference endpoints without DNS lookups. Invalid URLs fail closed as metered. */
object LocalEndpointClassifier {
    fun isLocalEndpoint(endpoint: String): Boolean {
        val host = runCatching { URI(endpoint.trim()).host }
            .getOrNull()
            ?.trim()
            ?.trim('[', ']')
            ?.substringBefore('%')
            ?.trimEnd('.')
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (host.isBlank()) return false

        if (
            host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
            host.endsWith(".lan") || host.endsWith(".home.arpa")
        ) return true

        parseIpv4(host)?.let { octets ->
            return isLocalIpv4(octets)
        }

        // InetAddress is called only for an IPv6 literal (contains ':'); hostname DNS is never used.
        // The JDK may normalize IPv4-mapped IPv6 literals to a 4-byte IPv4 address.
        if (!host.contains(':')) return false
        val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return false
        if (bytes.size == 4) {
            val mappedIpv4 = bytes.map { it.toInt() and 0xff }
            return isLocalIpv4(mappedIpv4)
        }
        if (bytes.size != 16) return false

        val unspecified = bytes.all { it.toInt() == 0 }
        val loopback = bytes.dropLast(1).all { it.toInt() == 0 } && bytes.last().toInt() == 1
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        val uniqueLocal = (first and 0xfe) == 0xfc       // fc00::/7
        val linkLocal = first == 0xfe && (second and 0xc0) == 0x80 // fe80::/10
        val siteLocal = first == 0xfe && (second and 0xc0) == 0xc0 // deprecated fec0::/10
        if (unspecified || loopback || uniqueLocal || linkLocal || siteLocal) return true

        // IPv4-mapped IPv6: ::ffff:a.b.c.d
        val mapped = bytes.take(10).all { it.toInt() == 0 } &&
            bytes[10].toInt() == -1 && bytes[11].toInt() == -1
        if (mapped) {
            val octets = bytes.takeLast(4).map { it.toInt() and 0xff }
            return isLocalIpv4(octets)
        }
        return false
    }

    private fun isLocalIpv4(octets: List<Int>): Boolean {
        if (octets.size != 4) return false
        val (a, b, _, _) = octets
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
            a == 127 || (a == 169 && b == 254) || octets.all { it == 0 }
    }

    private fun parseIpv4(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val values = ArrayList<Int>(4)
        for (part in parts) {
            if (part.isEmpty() || part.any { !it.isDigit() }) return null
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            values += value
        }
        return values
    }
}
