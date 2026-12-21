package `in`.diganta.aurabutler.data

import org.junit.Test
import org.junit.Assert.*

/** Unit tests for NvidiaApiKeyValidator — NVIDIA-only API key format validation. */
class NvidiaApiKeyValidatorTest {

    @Test
    fun `accepts nvapi- prefixed key`() {
        val result = NvidiaApiKeyValidator.validate("nvapi-xxxx1234abcd")
        assertTrue("nvapi- key should be valid", result.isValid)
        assertNull("nvapi- key should have no error", result.error)
    }

    @Test
    fun `accepts 56+ char key without nvapi- prefix`() {
        val key = "a".repeat(56)
        val result = NvidiaApiKeyValidator.validate(key)
        assertTrue("56+ char key should be valid", result.isValid)
        assertNull("56+ char key should have no error", result.error)
    }

    @Test
    fun `rejects short key without nvapi- prefix`() {
        val result = NvidiaApiKeyValidator.validate("shortkey123")
        assertFalse("short key should be invalid", result.isValid)
        assertNotNull("short key should have error", result.error)
    }

    @Test
    fun `accepts empty key as valid`() {
        val result = NvidiaApiKeyValidator.validate("")
        assertTrue("empty key should be valid", result.isValid)
        assertNull("empty key should have no error", result.error)
    }

    @Test
    fun `accepts blank key as valid`() {
        val result = NvidiaApiKeyValidator.validate("   ")
        assertTrue("blank key should be valid", result.isValid)
        assertNull("blank key should have no error", result.error)
    }

    @Test
    fun `rejects key with wrong prefix`() {
        val result = NvidiaApiKeyValidator.validate("gemini-abc123")
        assertFalse("gemini-prefixed key should be invalid", result.isValid)
        assertNotNull("gemini-prefixed key should have error", result.error)
    }

    @Test
    fun `accepts exactly 55 char key`() {
        val key = "a".repeat(55)
        val result = NvidiaApiKeyValidator.validate(key)
        assertFalse("55 char key without nvapi- should be invalid", result.isValid)
    }

    @Test
    fun `error message mentions nvapi- format`() {
        val result = NvidiaApiKeyValidator.validate("bad")
        assertNotNull(result.error)
        assertTrue("error should mention nvapi-", result.error!!.contains("nvapi-"))
    }
}
