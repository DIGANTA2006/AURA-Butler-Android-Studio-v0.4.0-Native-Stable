package `in`.diganta.aurabutler.runtime

import java.util.Locale
import java.util.regex.Pattern

/**
 * Prevents accidental credential leakage without treating ordinary programming
 * vocabulary (for example `apiKey`, `PIN`, or `authorization`) as a secret by itself.
 */
object SecretRedactor {
    private val sensitiveLabels = listOf(
        "password",
        "passcode",
        "pin",
        "otp",
        "cvv",
        "card number",
        "bank account",
        "upi pin",
        "api key",
        "secret key",
        "bearer token",
        "authorization",
        "aadhaar",
        "aadhar",
        "pan number",
        "private key",
        "recovery phrase"
    )

    private val highConfidenceSecretPatterns = listOf(
        Pattern.compile("""(?i)\b(?:gsk_|hf_)[A-Za-z0-9_-]{16,}\b"""),
        Pattern.compile("""\bsk-[A-Za-z0-9_-]{16,}\b"""),
        Pattern.compile("""\bAIza[0-9A-Za-z_-]{25,}\b"""),
        Pattern.compile("""\beyJ[A-Za-z0-9_-]{12,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b"""),
        Pattern.compile("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
        Pattern.compile("""(?<!\d)\d{12,19}(?!\d)"""),
        Pattern.compile(
            """(?i)\b(?:password|passcode|otp|cvv|upi\s*pin)\s*(?:is|=|:)\s*[\"']?(?!YOUR_|EXAMPLE|PLACEHOLDER|REPLACE_|<|\$\{)[^\s\"']{6,}[\"']?"""
        ),
        Pattern.compile(
            """(?i)\b(?:api[_ -]?key|secret[_ -]?key|bearer(?:\s+token)?)\s*(?:is|=|:)\s*[\"']?(?!YOUR_|EXAMPLE|PLACEHOLDER|REPLACE_|<|\$\{|System\.getenv|os\.getenv|BuildConfig\.)[A-Za-z0-9._-]{16,}[\"']?"""
        )
    )

    fun containsSensitive(value: String?): Boolean {
        val lower = value?.lowercase(Locale.ROOT) ?: return false
        return sensitiveLabels.any(lower::contains)
    }

    /** True only when the text appears to contain an actual credential/identifier. */
    fun containsLikelySecret(value: String?): Boolean =
        value?.let { input ->
            highConfidenceSecretPatterns.any { it.matcher(input).find() }
        } ?: false

    fun redact(value: String?, maxChars: Int = 2_000): String {
        var safe: String = value?.take(maxChars) ?: ""
        for (pattern in highConfidenceSecretPatterns) {
            safe = pattern.matcher(safe).replaceAll("[REDACTED SECRET]")
        }
        return safe
    }

    fun redactMap(values: Map<String, Any?>): Map<String, Any?> =
        values.mapValues { (key, value) ->
            if (containsSensitive(key)) {
                "[REDACTED]"
            } else {
                when (value) {
                    null -> null
                    is String -> redact(value, 500)
                    is Number, is Boolean -> value
                    else -> redact(value.toString(), 500)
                }
            }
        }
}
