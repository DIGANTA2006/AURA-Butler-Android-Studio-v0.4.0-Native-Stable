package `in`.diganta.aurabutler.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalEndpointClassifierTest {
    @Test
    fun detectsLocalhostAndPrivateIpv4Ranges() {
        listOf(
            "http://localhost:11434/v1/chat/completions",
            "http://sub.localhost:8000/api",
            "http://127.0.0.1:8000/api",
            "http://127.45.2.1:8000/api",
            "http://10.1.2.3:8000/api",
            "http://172.16.0.1:8000/api",
            "http://172.31.255.254:8000/api",
            "http://192.168.1.10:8000/api",
            "http://169.254.1.5:8000/api",
            "http://0.0.0.0:8000/api"
        ).forEach { assertTrue("Expected local endpoint: $it", LocalEndpointClassifier.isLocalEndpoint(it)) }
    }

    @Test
    fun detectsLocalDnsSuffixesAndIpv6LocalRanges() {
        listOf(
            "http://aura.local:8000/api",
            "http://model.lan:8000/api",
            "http://nas.home.arpa:8000/api",
            "http://[::1]:8000/api",
            "http://[fd12:3456:789a::10]:8000/api",
            "http://[fe80::1]:8000/api",
            "http://[::ffff:192.168.1.10]:8000/api",
            "http://[::ffff:10.0.0.8]:8000/api",
            "http://[::ffff:172.16.0.12]:8000/api"
        ).forEach { assertTrue("Expected local endpoint: $it", LocalEndpointClassifier.isLocalEndpoint(it)) }
    }

    @Test
    fun publicAndMalformedEndpointsAreNotClassifiedAsLocal() {
        listOf(
            "https://api.openai.com/v1/responses",
            "https://example.modal.run/v1/chat/completions",
            "https://8.8.8.8/dns-query",
            "https://192.0.2.10/api",
            "https://[::ffff:8.8.8.8]/api",
            "https://[::ffff:1.1.1.1]/api",
            "not-a-url",
            "/relative/path"
        ).forEach { assertFalse("Must not bypass metering: $it", LocalEndpointClassifier.isLocalEndpoint(it)) }
    }

    @Test
    fun meteringFailsClosedForMalformedAndPublicEndpoints() {
        listOf("https://api.openai.com", "not-a-url", "/relative").forEach {
            assertTrue(StudentBudgetPolicy.isMeteredEndpoint(it))
        }
        listOf("http://10.0.0.2:8000", "http://[fd00::2]:8000", "http://aura.local:8000").forEach {
            assertFalse(StudentBudgetPolicy.isMeteredEndpoint(it))
        }
    }
}
